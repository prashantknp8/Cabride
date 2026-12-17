package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Service.RideLifecycleEvents;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent.Type;
import com.cabride.ride_service.Dto.Request.CreateRouteChangeRequest;
import com.cabride.ride_service.Dto.Response.RouteChangeProposalResponse;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Service.RouteChangeProposalService;
import com.cabride.ride_service.Service.RouteInsertionService;
import com.cabride.ride_service.Dto.Request.RouteInsertionRequest;
import com.cabride.ride_service.Dto.Response.RouteInsertionResult;

import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RouteChangeProposalServiceImpl
        implements RouteChangeProposalService {

    private final RideLifecycleEvents lifecycleEvents;
    private final com.cabride.ride_service.Pricing.RideFareLedger fareLedger;
    private final RideRepository rideRepository;
    private final RideStopRepository rideStopRepository;
    private final RideBookingRepository rideBookingRepository;
    private final RideRequestRepository rideRequestRepository;

    private final RouteChangeProposalRepository proposalRepository;
    private final RouteChangeProposalStopRepository proposalStopRepository;
    private final PassengerConsentRepository consentRepository;

    private final RouteInsertionService routeInsertionService;

    @Value("${cabride.route-consent.expiry-minutes:5}")
    private long consentExpiryMinutes;

    @Value("${cabride.route-consent.ongoing-activation-enabled:false}")
    private boolean ongoingActivationEnabled;

    /**
     * Evaluates a proposed insertion and creates a consent proposal.
     *
     * The active route is not modified at this stage.
     */
    @Override
    @Transactional
    public RouteChangeProposalResponse createProposal(
            CreateRouteChangeRequest request,
            UUID requestingPassengerId
    ) {
        if (request == null || requestingPassengerId == null) {
            throw new IllegalArgumentException(
                    "Request and authenticated passenger are required"
            );
        }

        // Lock the ride to prevent two proposals from using the same route version.
        Ride ride = rideRepository.findByIdForUpdate(request.getRideId())
                .orElseThrow(() ->
                        new EntityNotFoundException("Ride not found")
                );

        boolean ongoing = ride.getStatus() == RideStatus.IN_PROGRESS;
        if (ride.getStatus() != RideStatus.ACCEPTED && !ongoing) {
            throw new IllegalStateException(
                    "Route proposals require an active ride"
            );
        }

        RideBooking requestingBooking = rideBookingRepository.findById(
                request.getBookingId()
        ).orElseThrow(() ->
                new EntityNotFoundException("Booking not found")
        );

        if (!requestingBooking.getRideId().equals(ride.getId())) {
            throw new IllegalArgumentException(
                    "Booking does not belong to this ride"
            );
        }

        // Prevent one passenger from creating a proposal using another passenger's booking.
        if (!requestingBooking.getPassengerId().equals(requestingPassengerId)) {
            throw new IllegalStateException(
                    "You cannot create a proposal for another passenger's booking"
            );
        }

        validateRequestingBooking(requestingBooking);

        // Serialize live proposals; do not replace a passenger's pending booking.
        if (ongoing) {
            if (requestingBooking.getStatus() != BookingStatus.PENDING_APPROVAL
                    || !Boolean.TRUE.equals(requestingBooking.getDeferredSeatReservation())) {
                throw new IllegalStateException("Live proposals require a new pending booking");
            }
            if (!proposalRepository.findByRideIdAndStatusIn(ride.getId(),
                    List.of(RouteChangeProposalStatus.PENDING)).isEmpty()) {
                throw new com.cabride.ride_service.Exception.RideConflictException("An ongoing route proposal is already pending");
            }
        } else {
            supersedePendingProposals(ride);
        }

        RouteInsertionRequest insertionRequest = new RouteInsertionRequest();
        insertionRequest.setRideId(request.getRideId());
        insertionRequest.setBookingId(request.getBookingId());
        insertionRequest.setPickupLatitude(request.getPickupLatitude());
        insertionRequest.setPickupLongitude(request.getPickupLongitude());
        insertionRequest.setDropLatitude(request.getDropLatitude());
        insertionRequest.setDropLongitude(request.getDropLongitude());

        // Reuse the existing OSRM route calculation and pooling constraints.
        RouteInsertionResult result =
                routeInsertionService.evaluateInsertion(insertionRequest);

        if (result == null || !result.isFeasible()) {
            throw new IllegalStateException(
                    result == null
                            ? "Route evaluation returned no result"
                            : result.getReason()
            );
        }

        Long currentVersion = ride.getRouteVersion() == null
                ? 0L
                : ride.getRouteVersion();

        RouteChangeProposal proposal = RouteChangeProposal.builder()
                .rideId(ride.getId())
                .requestingBookingId(request.getBookingId())
                .baseRouteVersion(currentVersion)
                .proposedRouteVersion(currentVersion + 1)
                .status(RouteChangeProposalStatus.PENDING)
                .expiresAt(LocalDateTime.now().plusMinutes(
                        consentExpiryMinutes
                ))
                .build();

        proposal = proposalRepository.save(proposal);

        // Persist a separate snapshot; never modify active stops before approval.
        saveProposedStops(proposal, result.getProposedStops());

        // Only passengers whose arrival times are affected need consent
        // for a pre-departure ACCEPTED ride.
        Set<UUID> affectedBookingIds = result.getPassengerImpacts()
                .stream()
                .filter(impact ->
                        impact.getMaximumDelaySeconds() > 0
                )
                .map(impact -> impact.getBookingId())
                .collect(Collectors.toSet());

        // For live routes, require consent from every confirmed passenger with a
        // remaining drop, even when the initial ETA estimate shows no delay.
        if (ongoing) {
            affectedBookingIds.addAll(remainingPassengerBookings(
                    rideStopRepository.findByRideIdOrderBySequenceAsc(ride.getId()),
                    requestingBooking.getId()));
        }

        log.info("[CONSENT-DIAG] proposal={} ride={} impacts={} affectedBookings={} extraDistanceMeters={} extraDurationSeconds={} pickupWaitSeconds={}",
                proposal.getId(), ride.getId(), result.getPassengerImpacts().size(),
                affectedBookingIds.size(), result.getAdditionalDistanceMeters(),
                result.getAdditionalDurationSeconds(), result.getPickupWaitSeconds());
        for (var impact : result.getPassengerImpacts()) {
            log.info("[CONSENT-DIAG] booking={} pickupEtaOriginal={} pickupEtaProposed={} pickupDelay={} dropEtaOriginal={} dropEtaProposed={} dropDelay={} maxDelay={}",
                    impact.getBookingId(), impact.getOriginalPickupEtaSeconds(),
                    impact.getProposedPickupEtaSeconds(), impact.getPickupDelaySeconds(),
                    impact.getOriginalDropEtaSeconds(), impact.getProposedDropEtaSeconds(),
                    impact.getDropDelaySeconds(), impact.getMaximumDelaySeconds());
        }

        createRequiredConsents(proposal, affectedBookingIds, ride);
        notifyProposal(Type.PROPOSAL_CREATED, proposal, ride);

        long requiredConsents = consentRepository.countByProposalIdAndStatus(
                proposal.getId(),
                PassengerConsentStatus.PENDING
        );

        log.info("[CONSENT-DIAG] proposal={} requiredConsents={} autoApprovalEligible={}",
                proposal.getId(), requiredConsents, requiredConsents == 0);

        // If nobody is affected, the proposal can be activated immediately.
        if (requiredConsents == 0 && (!ongoing || ongoingActivationEnabled)) {
            activateProposal(proposal, ride);
        }

        return toResponse(
                proposal,
                ongoing && !ongoingActivationEnabled && requiredConsents == 0
                        ? "Route proposal created. Ongoing activation is disabled."
                        : requiredConsents == 0
                        ? "No existing passenger consent was required. Route activated."
                        : "Route proposal created. Waiting for passenger consent."
        );
    }

    /**
     * Records an authenticated passenger's approval or rejection.
     */
    @Override
    @Transactional
    public RouteChangeProposalResponse submitConsent(
            UUID proposalId,
            UUID passengerId,
            boolean approved
    ) {
        // Read the proposal first to identify the ride that must be locked.
        RouteChangeProposal initialProposal =
                proposalRepository.findById(proposalId)
                        .orElseThrow(() ->
                                new EntityNotFoundException(
                                        "Route proposal not found"
                                )
                        );

        // Lock the ride first to serialize route changes for this ride.
        Ride ride = rideRepository.findByIdForUpdate(
                initialProposal.getRideId()
        ).orElseThrow(() ->
                new EntityNotFoundException("Ride not found")
        );

        // Lock the proposal after the ride to maintain consistent lock ordering.
        RouteChangeProposal proposal =
                proposalRepository.findByIdForUpdate(proposalId)
                        .orElseThrow(() ->
                                new EntityNotFoundException(
                                        "Route proposal not found"
                                )
                        );

        // Only pending proposals can receive consent responses.
        if (proposal.getStatus() != RouteChangeProposalStatus.PENDING) {
            if (proposal.getStatus() == RouteChangeProposalStatus.EXPIRED) {
                return toResponse(proposal, "Consent deadline has expired.");
            }

            throw new IllegalStateException(
                    "This proposal is no longer accepting consent"
            );
        }

        // Check the deadline directly before checking the passenger's response.
        // This ensures an expired proposal cannot accept consent, even if the
        // passenger has already responded or the consent record is not pending.
        if (proposal.getExpiresAt() == null
                || !LocalDateTime.now().isBefore(proposal.getExpiresAt())) {

            proposal.setStatus(RouteChangeProposalStatus.EXPIRED);
            proposalRepository.save(proposal);
            notifyProposal(Type.PROPOSAL_EXPIRED, proposal, ride);

            releasePendingBooking(
                    proposal,
                    RideRequestStatus.EXPIRED
            );

            return toResponse(
                    proposal,
                    "Consent deadline has expired."
            );
        }

        // A route change invalidates proposals created against an older version.
        long currentRouteVersion =
                ride.getRouteVersion() == null ? 0L : ride.getRouteVersion();

        if (currentRouteVersion != proposal.getBaseRouteVersion()) {
            proposal.setStatus(RouteChangeProposalStatus.SUPERSEDED);
            proposalRepository.save(proposal);
            notifyProposal(Type.PROPOSAL_SUPERSEDED, proposal, ride);

            releasePendingBooking(
                    proposal,
                    RideRequestStatus.REJECTED
            );

            return toResponse(
                    proposal,
                    "The active route changed. This proposal has been superseded."
            );
        }

        // Only passengers whose consent is required can respond.
        PassengerConsent consent =
                consentRepository.findByProposalIdAndPassengerId(
                        proposalId,
                        passengerId
                ).orElseThrow(() ->
                        new IllegalArgumentException(
                                "You are not required to respond to this proposal"
                        )
                );

        // Prevent a passenger from changing or submitting their response twice.
        if (consent.getStatus() != PassengerConsentStatus.PENDING) {
            throw new IllegalStateException(
                    "You have already responded to this proposal"
            );
        }

        // Record the passenger's decision and response timestamp.
        consent.setStatus(
                approved
                        ? PassengerConsentStatus.APPROVED
                        : PassengerConsentStatus.REJECTED
        );
        consent.setRespondedAt(LocalDateTime.now());

        consentRepository.save(consent);

        // A single rejection is sufficient to reject the entire proposal.
        if (!approved) {
            proposal.setStatus(RouteChangeProposalStatus.REJECTED);
            proposalRepository.save(proposal);
            notifyProposal(Type.PROPOSAL_REJECTED, proposal, ride);

            releasePendingBooking(
                    proposal,
                    RideRequestStatus.REJECTED
            );

            return toResponse(
                    proposal,
                    "A required passenger rejected the route change."
            );
        }

        // Activate the new route only after every required passenger approves.
        long pendingCount = consentRepository.countByProposalIdAndStatus(
                proposalId,
                PassengerConsentStatus.PENDING
        );

        if (pendingCount == 0) {
            if (ride.getStatus() == RideStatus.IN_PROGRESS && !ongoingActivationEnabled) {
                return toResponse(proposal, "All passengers approved. Ongoing activation is disabled.");
            }
            boolean activated = activateProposal(proposal, ride);

            return toResponse(
                    proposal,
                    activated
                            ? "All passengers approved. Route activated."
                            : "Proposal could not be activated because it expired or the route changed."
            );
        }

        return toResponse(
                proposal,
                "Consent recorded. Waiting for remaining passengers."
        );
    }

    /**
     * Returns proposal details.
     */
    @Override
    @Transactional(readOnly = true)
    public RouteChangeProposalResponse getProposal(UUID proposalId) {
        RouteChangeProposal proposal = proposalRepository.findById(proposalId)
                .orElseThrow(() ->
                        new EntityNotFoundException("Proposal not found")
                );

        return toResponse(proposal, "Route proposal details");
    }

    private void validateRequestingBooking(RideBooking booking) {
        if (booking.getStatus() == BookingStatus.REJECTED
                || booking.getStatus() == BookingStatus.CANCELLED
                || booking.getStatus() == BookingStatus.COMPLETED) {
            throw new IllegalStateException(
                    "This booking cannot request a route change"
            );
        }
    }

    /**
     * Replaces older pending proposals so approvals cannot be reused.
     */

    private void saveProposedStops(
            RouteChangeProposal proposal,
            List<RideStop> proposedStops
    ) {
        if (proposedStops == null || proposedStops.isEmpty()) {
            throw new IllegalStateException(
                    "Proposed route does not contain any stops"
            );
        }

        List<RouteChangeProposalStop> snapshots = new ArrayList<>();

        for (int i = 0; i < proposedStops.size(); i++) {
            RideStop stop = proposedStops.get(i);

            snapshots.add(RouteChangeProposalStop.builder()
                    .proposalId(proposal.getId())
                    .sourceStopId(stop.getId())
                    .bookingId(stop.getBookingId())
                    .stopType(stop.getStopType())
                    .latitude(stop.getLatitude())
                    .longitude(stop.getLongitude())
                    .sequence(i + 1)
                    .status(stop.getStatus())
                    .build());
        }

        proposalStopRepository.saveAll(snapshots);
    }

    /**
     * Creates one consent record for each affected, confirmed existing passenger.
     */
    private void createRequiredConsents(
            RouteChangeProposal proposal,
            Set<UUID> affectedBookingIds, Ride ride
    ) {
        for (UUID bookingId : affectedBookingIds) {
            RideBooking booking = rideBookingRepository.findById(bookingId)
                    .orElse(null);

            // Only officially confirmed passengers participate in consent.
            if (booking == null
                    || booking.getStatus() != BookingStatus.CONFIRMED) {
                if (ride.getStatus() == RideStatus.IN_PROGRESS) {
                    throw new IllegalStateException("Live consent requires a confirmed booking");
                }
                continue;
            }
            if (ride.getStatus() == RideStatus.IN_PROGRESS
                    && (!Objects.equals(ride.getId(), booking.getRideId())
                        || booking.getPassengerId() == null)) {
                throw new IllegalStateException("Invalid live consent booking");
            }

            // The passenger requesting the new insertion is not an existing passenger.
            if (bookingId.equals(proposal.getRequestingBookingId())) {
                continue;
            }

            PassengerConsent consent = PassengerConsent.builder()
                    .proposalId(proposal.getId())
                    .bookingId(booking.getId())
                    .passengerId(booking.getPassengerId())
                    .status(PassengerConsentStatus.PENDING)
                    .build();

            consentRepository.save(consent);
            lifecycleEvents.proposal(Type.CONSENT_REQUESTED, ride, proposal, Set.of(booking.getPassengerId()), false);
        }
    }

    /**
     * Activates the stored route snapshot only after all required approvals.
     */
    /**
     * Activates the stored route snapshot only after all required approvals.
     *
     * Existing RideStop records are reused to preserve their database identities.
     * Newly inserted stops are created from the approved snapshot.
     */

    // Live activation is opt-in until database integration tests have passed.
    static void validateActivationRideStatus(RideStatus status) {
        validateActivationRideStatus(status, false);
    }

    static void validateActivationRideStatus(RideStatus status, boolean enabled) {
        if (status == RideStatus.IN_PROGRESS) {
            if (!enabled) throw new com.cabride.ride_service.Exception.RideConflictException("Ongoing route activation is disabled");
            return;
        }
        if (status != RideStatus.ACCEPTED) {
            throw new com.cabride.ride_service.Exception.RideConflictException("Route activation requires an accepted ride");
        }
    }

    static Set<UUID> remainingPassengerBookings(List<RideStop> stops, UUID requestingBookingId) {
        Set<UUID> required = new HashSet<>();
        for (RideStop stop : stops) {
            if (stop.getStopType() == StopType.DROP && !isFinished(stop.getStatus())
                    && !Objects.equals(requestingBookingId, stop.getBookingId())) {
                if (stop.getBookingId() == null) {
                    throw new IllegalStateException("Remaining drop has no booking");
                }
                required.add(stop.getBookingId());
            }
        }
        return required;
    }

    // Verify current passenger identities, not merely the number of approvals.
    static void validateLiveConsentCoverage(UUID proposalId, UUID rideId,
            Set<UUID> required, List<PassengerConsent> approvals,
            Function<UUID, RideBooking> bookingLookup) {
        for (UUID bookingId : required) {
            RideBooking booking = bookingLookup.apply(bookingId);
            if (booking == null || booking.getStatus() != BookingStatus.CONFIRMED
                    || !Objects.equals(bookingId, booking.getId())
                    || !Objects.equals(rideId, booking.getRideId())
                    || booking.getPassengerId() == null) {
                throw new IllegalStateException("Invalid current consent booking");
            }
            long matching = approvals.stream().filter(consent ->
                    Objects.equals(bookingId, consent.getBookingId())
                    && Objects.equals(proposalId, consent.getProposalId())
                    && Objects.equals(booking.getPassengerId(), consent.getPassengerId())
                    && consent.getStatus() == PassengerConsentStatus.APPROVED).count();
            if (matching != 1) {
                throw new IllegalStateException("Missing or duplicate current passenger approval");
            }
        }
    }

    private static boolean isFinished(StopStatus status) {
        return status == StopStatus.COMPLETED || status == StopStatus.SKIPPED;
    }

    // Reject stale snapshots rather than rewriting executed route history.
    static void validateFinishedStops(List<RideStop> current,
                                      List<RouteChangeProposalStop> snapshots) {
        Map<UUID, RideStop> byId = current.stream()
                .collect(Collectors.toMap(RideStop::getId, Function.identity()));
        Set<UUID> preserved = new HashSet<>();
        for (RouteChangeProposalStop snapshot : snapshots) {
            RideStop source = byId.get(snapshot.getSourceStopId());
            if (source != null && isFinished(source.getStatus())) {
                if (!preserved.add(source.getId())
                        || source.getStatus() != snapshot.getStatus()
                        || !Objects.equals(source.getSequence(), snapshot.getSequence())
                        || !Objects.equals(source.getBookingId(), snapshot.getBookingId())
                        || source.getStopType() != snapshot.getStopType()
                        || !Objects.equals(source.getLatitude(), snapshot.getLatitude())
                        || !Objects.equals(source.getLongitude(), snapshot.getLongitude())) {
                    throw new IllegalStateException("Proposal modifies a finished route stop");
                }
            } else if (isFinished(snapshot.getStatus())) {
                throw new IllegalStateException("Proposal introduces a finished route stop");
            }
        }
        if (current.stream().anyMatch(stop -> isFinished(stop.getStatus())
                && !preserved.contains(stop.getId()))) {
            throw new IllegalStateException("Proposal removes a finished route stop");
        }
    }

    // Consent must never authorize changing the identity or execution state of an existing stop.
    static void validateExistingStopIdentity(List<RideStop> current,
                                             List<RouteChangeProposalStop> snapshots) {
        Map<UUID, RideStop> byId = current.stream()
                .collect(Collectors.toMap(RideStop::getId, Function.identity()));
        for (RouteChangeProposalStop snapshot : snapshots) {
            if (snapshot.getSourceStopId() == null) {
                if (snapshot.getStatus() != StopStatus.PENDING) {
                    throw new IllegalStateException("New route stops must be pending");
                }
                continue;
            }
            RideStop source = byId.get(snapshot.getSourceStopId());
            if (source == null || source.getStatus() != snapshot.getStatus()
                    || source.getStopType() != snapshot.getStopType()
                    || !Objects.equals(source.getBookingId(), snapshot.getBookingId())
                    || !Objects.equals(source.getLatitude(), snapshot.getLatitude())
                    || !Objects.equals(source.getLongitude(), snapshot.getLongitude())
                    || (source.getStatus() == StopStatus.ARRIVED
                        && !Objects.equals(source.getSequence(), snapshot.getSequence()))) {
                throw new IllegalStateException("Proposal modifies an existing route stop");
            }
        }
    }

    private boolean activateProposal(
            RouteChangeProposal proposal,
            Ride ride
    ) {
        validateActivationRideStatus(ride.getStatus(), ongoingActivationEnabled);

        // Only pending proposals can change the active route.
        if (proposal.getStatus() != RouteChangeProposalStatus.PENDING) {
            return false;
        }

        // Prevent activation if the proposal has expired.
        if (proposal.getExpiresAt() == null
                || !proposal.getExpiresAt().isAfter(LocalDateTime.now())) {
            proposal.setStatus(RouteChangeProposalStatus.EXPIRED);
            proposalRepository.save(proposal);
            notifyProposal(Type.PROPOSAL_EXPIRED, proposal, ride);
            releasePendingBooking(
                    proposal,
                    RideRequestStatus.EXPIRED
            );
            return false;
        }

        // Compare route versions to detect concurrent route modifications.
        Long activeVersion = ride.getRouteVersion() == null
                ? 0L
                : ride.getRouteVersion();

        if (!Objects.equals(activeVersion, proposal.getBaseRouteVersion())) {
            proposal.setStatus(RouteChangeProposalStatus.SUPERSEDED);
            proposalRepository.save(proposal);
            notifyProposal(Type.PROPOSAL_SUPERSEDED, proposal, ride);
            releasePendingBooking(
                    proposal,
                    RideRequestStatus.REJECTED
            );
            return false;
        }

        // The next route version must be exactly one greater than the active version.
        if (!Objects.equals(proposal.getProposedRouteVersion(), activeVersion + 1)) {
            throw new IllegalStateException(
                    "Invalid proposed route version"
            );
        }

        // Recheck persisted consent before any route mutation.
        if (consentRepository.findByProposalId(proposal.getId()).stream()
                .anyMatch(consent -> consent.getStatus() != PassengerConsentStatus.APPROVED)) {
            throw new IllegalStateException("All required passenger consents must be approved");
        }

        // Load the approved route snapshot in its intended stop order.
        List<RouteChangeProposalStop> snapshots =
                proposalStopRepository.findByProposalIdOrderBySequenceAsc(
                        proposal.getId()
                );

        if (snapshots == null || snapshots.isEmpty()) {
            throw new IllegalStateException(
                    "Proposed route snapshot is missing"
            );
        }

        // Load the currently active route.
        List<RideStop> currentStops =
                rideStopRepository.findByRideIdOrderBySequenceAsc(
                        ride.getId()
                );

        if (currentStops == null) {
            currentStops = new ArrayList<>();
        }

        // Ensure every existing active stop is represented exactly once.
        Set<UUID> snapshotSourceIds = snapshots.stream()
                .map(RouteChangeProposalStop::getSourceStopId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<UUID> currentStopIds = currentStops.stream()
                .map(RideStop::getId)
                .collect(Collectors.toSet());

        long nonNullSourceCount = snapshots.stream()
                .filter(snapshot -> snapshot.getSourceStopId() != null)
                .count();

        if (snapshotSourceIds.size() != nonNullSourceCount) {
            throw new IllegalStateException(
                    "Proposed route contains duplicate existing stops"
            );
        }

        if (!snapshotSourceIds.equals(currentStopIds)) {
            throw new IllegalStateException(
                    "The active route stops changed after proposal creation"
            );
        }

        // Ensure proposed sequence numbers are positive and unique.
        Set<Integer> sequences = new HashSet<>();

        for (RouteChangeProposalStop snapshot : snapshots) {
            if (snapshot.getSequence() <= 0
                    || !sequences.add(snapshot.getSequence())) {
                throw new IllegalStateException(
                        "Proposed route contains invalid stop sequences"
                );
            }
        }

        validateFinishedStops(currentStops, snapshots);
        validateExistingStopIdentity(currentStops, snapshots);

        // Revalidate the exact approved route under the ride lock.
        if (ride.getStatus() == RideStatus.IN_PROGRESS) {
            RideBooking liveBooking = rideBookingRepository.findById(proposal.getRequestingBookingId())
                    .orElseThrow(() -> new IllegalStateException("Requesting booking not found"));
            if (!Objects.equals(ride.getId(), liveBooking.getRideId())
                    || liveBooking.getStatus() != BookingStatus.PENDING_APPROVAL
                    || !Boolean.TRUE.equals(liveBooking.getDeferredSeatReservation())) {
                throw new IllegalStateException("Invalid live requesting booking");
            }
            validateLiveConsentCoverage(proposal.getId(), ride.getId(),
                    remainingPassengerBookings(currentStops, proposal.getRequestingBookingId()),
                    consentRepository.findByProposalId(proposal.getId()),
                    bookingId -> rideBookingRepository.findById(bookingId).orElse(null));
            RouteInsertionResult live = routeInsertionService.revalidateApprovedRoute(
                    ride.getId(), proposal.getRequestingBookingId(), snapshots);
            if (live == null || !live.isFeasible()) {
                throw new IllegalStateException(live == null ? "Live route validation unavailable" : live.getReason());
            }
        }

        // Validate pickup/drop-off ordering before modifying database records.
        List<RideStop> validationStops = snapshots.stream()
                .map(snapshot -> RideStop.builder()
                        .bookingId(snapshot.getBookingId())
                        .stopType(snapshot.getStopType())
                        .latitude(snapshot.getLatitude())
                        .longitude(snapshot.getLongitude())
                        .sequence(snapshot.getSequence())
                        .status(snapshot.getStatus())
                        .build())
                .toList();

        if (!RouteOrderValidator.isPickupBeforeDrop(validationStops)) {
            throw new IllegalStateException(
                    "Proposed route has an invalid pickup/drop-off order"
            );
        }

        // Index existing stops so their database identities can be preserved.
        Map<UUID, RideStop> existingStops = currentStops.stream()
                .collect(Collectors.toMap(
                        RideStop::getId,
                        Function.identity()
                ));

        // Move existing sequence numbers temporarily to avoid unique-key collisions.
        List<RideStop> mutableStops = currentStops.stream()
                .filter(stop -> !isFinished(stop.getStatus())).toList();
        for (int i = 0; i < mutableStops.size(); i++) {
            mutableStops.get(i).setSequence(-(i + 1));
        }

        if (!mutableStops.isEmpty()) {
            rideStopRepository.saveAllAndFlush(mutableStops);
        }

        List<RideStop> activatedStops = new ArrayList<>();

        for (RouteChangeProposalStop snapshot : snapshots) {
            RideStop stop;

            if (snapshot.getSourceStopId() != null) {
                // Reuse an existing stop rather than creating a duplicate.
                stop = existingStops.get(snapshot.getSourceStopId());

                if (stop == null) {
                    throw new IllegalStateException(
                            "An existing route stop could not be found"
                    );
                }
            } else {
                // A null source ID identifies a newly inserted pickup/drop-off.
                stop = RideStop.builder()
                        .rideId(ride.getId())
                        .build();
            }

            // Finished records retain their original values and completion timestamps.
            if (isFinished(stop.getStatus())) {
                continue;
            }

            // Apply the approved snapshot values to the active stop.
            stop.setRideId(ride.getId());
            stop.setBookingId(snapshot.getBookingId());
            stop.setStopType(snapshot.getStopType());
            stop.setLatitude(snapshot.getLatitude());
            stop.setLongitude(snapshot.getLongitude());
            stop.setSequence(snapshot.getSequence());
            stop.setStatus(snapshot.getStatus());

            activatedStops.add(stop);
        }

        // Persist the final ordered route.
        rideStopRepository.saveAll(activatedStops);

        // Update the route version after the new route has been persisted.
        ride.setRouteVersion(proposal.getProposedRouteVersion());
        rideRepository.save(ride);

        // Mark the proposal as successfully activated.
        proposal.setStatus(RouteChangeProposalStatus.APPROVED);
        proposalRepository.save(proposal);
        notifyProposal(Type.PROPOSAL_APPROVED, proposal, ride);

        // Only newly created shared bookings need confirmation here.
// Existing confirmed bookings must remain unchanged.
        RideBooking requestingBooking = rideBookingRepository
                .findById(proposal.getRequestingBookingId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Requesting booking not found"
                ));

        if (requestingBooking.getStatus() == BookingStatus.PENDING_APPROVAL) {

            RideRequest rideRequest = rideRequestRepository
                    .findById(requestingBooking.getRideRequestId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Ride request not found"
                    ));

            if (rideRequest.getStatus() != RideRequestStatus.REQUESTED
                    || !rideRequest.getPassengerId().equals(
                    requestingBooking.getPassengerId())) {
                throw new IllegalStateException(
                        "Ride request is no longer eligible for confirmation"
                );
            }

            requestingBooking.setStatus(BookingStatus.CONFIRMED);
            rideBookingRepository.save(requestingBooking);
            lifecycleEvents.booking(Type.BOOKING_CONFIRMED, ride, requestingBooking);

            rideRequest.setStatus(RideRequestStatus.MATCHED);
            rideRequestRepository.save(rideRequest);
        } else if (requestingBooking.getStatus() != BookingStatus.CONFIRMED) {
            throw new IllegalStateException(
                    "Requesting booking cannot be activated"
            );
        }


        if (ride.getStatus() == RideStatus.IN_PROGRESS) fareLedger.replan(ride);
        lifecycleEvents.ride(Type.ROUTE_VERSION_CHANGED, ride);
        lifecycleEvents.ride(Type.FARE_UPDATED, ride);
        return true;
    }


    private void notifyProposal(Type type, RouteChangeProposal proposal, Ride ride) {
        Set<UUID> recipients = new HashSet<>();
        rideBookingRepository.findById(proposal.getRequestingBookingId())
                .filter(b -> Objects.equals(ride.getId(), b.getRideId()))
                .ifPresent(b -> { if (b.getPassengerId() != null) recipients.add(b.getPassengerId()); });
        for (PassengerConsent consent : consentRepository.findByProposalId(proposal.getId())) {
            if (consent.getPassengerId() != null) recipients.add(consent.getPassengerId());
        }
        lifecycleEvents.proposal(type, ride, proposal, recipients, true);
    }

    @Override
    @Transactional
    public RouteChangeProposalResponse cancelProposal(UUID proposalId, UUID passengerId) {
        RouteChangeProposal initial = proposalRepository.findById(proposalId).orElseThrow();
        Ride ride = rideRepository.findByIdForUpdate(initial.getRideId()).orElseThrow();
        RouteChangeProposal proposal = proposalRepository.findByIdForUpdate(proposalId).orElseThrow();
        RideBooking booking = rideBookingRepository.findById(proposal.getRequestingBookingId()).orElseThrow();
        if (passengerId == null || !passengerId.equals(booking.getPassengerId())
                || !Objects.equals(ride.getId(), booking.getRideId())) {
            throw new org.springframework.security.access.AccessDeniedException("Not the requesting passenger");
        }
        if (proposal.getStatus() != RouteChangeProposalStatus.PENDING) {
            return toResponse(proposal, "Proposal is already closed.");
        }
        if (booking.getStatus() != BookingStatus.PENDING_APPROVAL) {
            throw new com.cabride.ride_service.Exception.RideConflictException("Only pending bookings can be cancelled here");
        }
        boolean expired = proposal.getExpiresAt() == null
                || !proposal.getExpiresAt().isAfter(LocalDateTime.now());
        proposal.setStatus(expired ? RouteChangeProposalStatus.EXPIRED : RouteChangeProposalStatus.REJECTED);
        proposalRepository.save(proposal);
        releasePendingBooking(proposal, expired ? RideRequestStatus.EXPIRED : RideRequestStatus.CANCELLED);
        notifyProposal(expired ? Type.PROPOSAL_EXPIRED : Type.PROPOSAL_REJECTED, proposal, ride);
        return toResponse(proposal, expired ? "Consent deadline has expired." : "Proposal cancelled.");
    }

    @Override
    @Transactional
    public void expireProposal(UUID rideId, UUID proposalId) {
        Ride ride = rideRepository.findByIdForUpdate(rideId).orElseThrow();
        RouteChangeProposal proposal = proposalRepository.findByIdForUpdate(proposalId).orElseThrow();
        if (!rideId.equals(proposal.getRideId()) || proposal.getStatus() != RouteChangeProposalStatus.PENDING
                || (proposal.getExpiresAt() != null && proposal.getExpiresAt().isAfter(LocalDateTime.now()))) return;
        proposal.setStatus(RouteChangeProposalStatus.EXPIRED);
        proposalRepository.save(proposal);
        releasePendingBooking(proposal, RideRequestStatus.EXPIRED);
        notifyProposal(Type.PROPOSAL_EXPIRED, proposal, ride);
    }

    private RouteChangeProposalResponse toResponse(
            RouteChangeProposal proposal,
            String message
    ) {
        return new RouteChangeProposalResponse(
                proposal.getId(),
                proposal.getRideId(),
                proposal.getBaseRouteVersion(),
                proposal.getProposedRouteVersion(),
                proposal.getStatus(),
                proposal.getExpiresAt(),
                message
        );
    }
    /**
     * Marks older pending proposals as superseded when a new route-change
     * proposal is submitted for the same ride.
     *
     * This ensures that passengers cannot approve multiple proposals
     * based on different versions of the same route.
     */
    private void supersedePendingProposals(Ride ride) {
        UUID rideId = ride.getId();

        // Find all proposals that are still waiting for passenger consent.
        List<RouteChangeProposal> pendingProposals =
                proposalRepository.findByRideIdAndStatusIn(
                        rideId,
                        List.of(RouteChangeProposalStatus.PENDING)
                );

        if (pendingProposals.isEmpty()) {
            return;
        }

        // These proposals are no longer valid because a newer proposal exists.
        for (RouteChangeProposal proposal : pendingProposals) {
            boolean expired = proposal.getExpiresAt() == null
                    || !proposal.getExpiresAt().isAfter(LocalDateTime.now());

            proposal.setStatus(
                    expired
                            ? RouteChangeProposalStatus.EXPIRED
                            : RouteChangeProposalStatus.SUPERSEDED
            );

            notifyProposal(expired ? Type.PROPOSAL_EXPIRED : Type.PROPOSAL_SUPERSEDED, proposal, ride);
            releasePendingBooking(
                    proposal,
                    expired
                            ? RideRequestStatus.EXPIRED
                            : RideRequestStatus.REJECTED
            );
        }

        proposalRepository.saveAll(pendingProposals);
    }
    /**
     * Releases a reserved seat when a pending route proposal cannot proceed.
     * Only pending bookings release seats, making this operation safe to repeat.
     */
    private void releasePendingBooking(
            RouteChangeProposal proposal,
            RideRequestStatus requestStatus
    ) {
        RideBooking booking = rideBookingRepository
                .findById(proposal.getRequestingBookingId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Requesting booking not found"
                ));

        // Confirmed bookings have already consumed their reserved seat.
        if (booking.getStatus() != BookingStatus.PENDING_APPROVAL) {
            return;
        }

        Ride ride = rideRepository.findById(proposal.getRideId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Ride not found"
                ));

        // Restore the seat previously reserved by this booking.
        if (RemainingRouteCapacityValidator.consumesLegacySeat(booking.getDeferredSeatReservation())) {
            ride.setAvailableSeats(Math.addExact(ride.getAvailableSeats(), 1));
            rideRepository.save(ride);
        }

        booking.setStatus(requestStatus == RideRequestStatus.CANCELLED
                ? BookingStatus.CANCELLED : BookingStatus.REJECTED);
        rideBookingRepository.save(booking);
        lifecycleEvents.booking(Type.BOOKING_CANCELLED, ride, booking);

        RideRequest request = rideRequestRepository
                .findById(booking.getRideRequestId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Ride request not found"
                ));

        if (request.getStatus() == RideRequestStatus.REQUESTED) {
            request.setStatus(requestStatus);
            rideRequestRepository.save(request);
        }
    }
}