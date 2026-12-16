
package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Client.Coordinate;
import com.cabride.ride_service.Client.RouteResult;
import com.cabride.ride_service.Dto.Request.RouteInsertionRequest;
import com.cabride.ride_service.Dto.Response.RouteInsertionCandidate;
import com.cabride.ride_service.Dto.Response.RouteInsertionResult;
import com.cabride.ride_service.Entity.Ride;
import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.RideStatus;
import com.cabride.ride_service.Enums.RideType;
import com.cabride.ride_service.Enums.StopStatus;
import com.cabride.ride_service.Enums.StopType;
import com.cabride.ride_service.Exception.RoutingException;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideStopRepository;
import com.cabride.ride_service.Service.RouteCalculationService;
import com.cabride.ride_service.Service.LiveRouteContextService;
import com.cabride.ride_service.Service.RouteInsertionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import com.cabride.ride_service.Client.RouteLegResult;
import com.cabride.ride_service.Dto.Response.PassengerDetourResult;
import com.cabride.ride_service.Enums.StopType;


@Service
@lombok.extern.slf4j.Slf4j
@RequiredArgsConstructor
public class RouteInsertionServiceImpl implements RouteInsertionService {

    // Maximum additional delay allowed for any existing passenger.
    @Value("${cabride.matching.max-passenger-delay-seconds:300}")
    private double maxPassengerDelaySeconds;

    // Maximum time from the route's starting point to the new passenger's pickup.
    @Value("${cabride.matching.max-pickup-wait-seconds:300}")
    private double maxPickupWaitSeconds;

    // Maximum permitted increase in total route distance.
    @Value("${cabride.matching.max-route-detour-percentage:0.15}")
    private double maxRouteDetourPercentage;

    private final RideRepository rideRepository;
    private final RideStopRepository rideStopRepository;
    private final RouteCalculationService routeCalculationService;
    private final LiveRouteContextService liveRouteContextService;

    // Optional setter preserves the existing constructor used by unit tests.
    private com.cabride.ride_service.Repository.RideBookingRepository bookingRepository;

    @org.springframework.beans.factory.annotation.Autowired
    void setBookingRepository(com.cabride.ride_service.Repository.RideBookingRepository repository) {
        this.bookingRepository = repository;
    }

    private long remainingCapacity(Ride ride, List<RideStop> stops) {
        if (bookingRepository == null) {
            return RemainingRouteCapacityValidator.legacyCapacity(ride.getAvailableSeats(), stops);
        }
        Set<UUID> drops = new HashSet<>();
        for (RideStop stop : stops) {
            if (stop.getStopType() == StopType.DROP) drops.add(stop.getBookingId());
        }
        Set<UUID> deferred = new HashSet<>();
        Set<UUID> found = new HashSet<>();
        for (var booking : bookingRepository.findByRideId(ride.getId())) {
            if (drops.contains(booking.getId())) {
                found.add(booking.getId());
                if (Boolean.TRUE.equals(booking.getDeferredSeatReservation())) deferred.add(booking.getId());
            }
        }
        if (!found.equals(drops)) return -1;
        return RemainingRouteCapacityValidator.capacityFromReservations(ride.getAvailableSeats(), stops, deferred);
    }

    /** Revalidate the exact approved snapshot, without searching alternative routes. */
    @Override
    public RouteInsertionResult revalidateApprovedRoute(UUID rideId, UUID bookingId,
            List<com.cabride.ride_service.Entity.RouteChangeProposalStop> snapshots) {
        if (rideId == null || bookingId == null || snapshots == null || snapshots.isEmpty())
            return infeasible("Approved route snapshot is required");
        Ride ride = rideRepository.findById(rideId).orElse(null);
        if (ride == null || ride.getStatus() != RideStatus.IN_PROGRESS
                || ride.getRideType() != RideType.SHARED || ride.getAvailableSeats() == null
                || ride.getAvailableSeats() < 0) return infeasible("Invalid ongoing ride");
        var context = liveRouteContextService.load(rideId).orElse(null);
        if (context == null) return infeasible("Fresh live route context is required");
        List<RideStop> original = context.remainingStops();
        List<RideStop> all = new ArrayList<>(context.finishedStops());
        all.addAll(original);
        Map<UUID, RideStop> byId = new HashMap<>();
        for (RideStop stop : all) byId.put(stop.getId(), stop);
        Set<UUID> seen = new HashSet<>();
        Set<UUID> onboard = new HashSet<>();
        for (RideStop stop : context.finishedStops()) {
            if (stop.getStatus() == StopStatus.COMPLETED && stop.getStopType() == StopType.PICKUP
                    && original.stream().anyMatch(r -> r.getStopType() == StopType.DROP
                    && Objects.equals(r.getBookingId(), stop.getBookingId()))) onboard.add(stop.getBookingId());
        }
        List<RideStop> proposed = new ArrayList<>();
        int pickup = -1, drop = -1, sequence = 0;
        for (var snapshot : snapshots) {
            if (snapshot == null || snapshot.getSequence() == null || snapshot.getSequence() <= sequence
                    || snapshot.getLatitude() == null || snapshot.getLongitude() == null
                    || !isValidCoordinate(snapshot.getLatitude(), snapshot.getLongitude()))
                return infeasible("Invalid approved stop");
            sequence = snapshot.getSequence();
            if (snapshot.getSourceStopId() != null) {
                RideStop source = byId.get(snapshot.getSourceStopId());
                if (source == null || !seen.add(source.getId()) || source.getStatus() != snapshot.getStatus()
                        || source.getStopType() != snapshot.getStopType()
                        || !Objects.equals(source.getBookingId(), snapshot.getBookingId())
                        || !Objects.equals(source.getLatitude(), snapshot.getLatitude())
                        || !Objects.equals(source.getLongitude(), snapshot.getLongitude()))
                    return infeasible("Approved route snapshot is stale");
                if (source.getStatus() == StopStatus.COMPLETED || source.getStatus() == StopStatus.SKIPPED) {
                    if (!Objects.equals(source.getSequence(), snapshot.getSequence()))
                        return infeasible("Finished stop was reordered");
                    continue;
                }
                proposed.add(source);
            } else {
                if (!bookingId.equals(snapshot.getBookingId()) || snapshot.getStatus() != StopStatus.PENDING)
                    return infeasible("Invalid new passenger stop");
                if (snapshot.getStopType() == StopType.PICKUP && pickup < 0) pickup = proposed.size();
                else if (snapshot.getStopType() == StopType.DROP && drop < 0) drop = proposed.size();
                else return infeasible("Duplicate or invalid new stop");
                proposed.add(createStop(bookingId, snapshot.getStopType(), snapshot.getLatitude(), snapshot.getLongitude()));
            }
        }
        if (seen.size() != all.size() || pickup < 0 || drop <= pickup
                || !preservesFixedStops(original, proposed)) return infeasible("Approved route is incomplete or reordered");
        long capacity = remainingCapacity(ride, original);
        if (!RemainingRouteCapacityValidator.isFeasible(original, onboard, capacity)
                || !RemainingRouteCapacityValidator.isFeasible(proposed, onboard, capacity))
            return infeasible("Approved route exceeds capacity or has invalid stop order");
        try {
            RouteResult baseline = routeCalculationService.calculateRoute(toCoordinates(original, context.origin()));
            RouteResult candidate = routeCalculationService.calculateRoute(toCoordinates(proposed, context.origin()));
            if (baseline == null || candidate == null || !Double.isFinite(baseline.getDurationSeconds())
                    || !Double.isFinite(candidate.getDurationSeconds()) || baseline.getDurationSeconds() < 0
                    || candidate.getDurationSeconds() < 0 || candidate.getDistanceMeters() < 0)
                return infeasible("Invalid routing result");
            var impacts = calculatePassengerImpacts(original, baseline, proposed, candidate, true, onboard);
            double wait = calculatePickupWaitSeconds(pickup + 1, candidate);
            double distance = candidate.getDistanceMeters() - baseline.getDistanceMeters();
            if (!satisfiesPoolingConstraints(distance, baseline.getDistanceMeters(), wait, impacts))
                return infeasible("Approved route no longer satisfies pooling constraints");
            return new RouteInsertionResult(true, "Approved route remains feasible", distance,
                    candidate.getDurationSeconds() - baseline.getDurationSeconds(), proposed, pickup, drop, wait, impacts);
        } catch (RoutingException ex) {
            return infeasible("Approved route routing failed");
        }
    }

    /**
     * Evaluates possible pickup/drop-off insertions using actual road routes.
     *
     * The candidate with the lowest additional travel duration is selected.
     */
    @Override
    public RouteInsertionResult evaluateInsertion(
            RouteInsertionRequest request
    ) {
        // Validate the incoming request.
        if (request == null
                || request.getRideId() == null
                || request.getBookingId() == null) {
            return infeasible("Ride ID and booking ID are required");
        }

        if (!isValidCoordinate(
                request.getPickupLatitude(),
                request.getPickupLongitude()
        ) || !isValidCoordinate(
                request.getDropLatitude(),
                request.getDropLongitude()
        )) {
            return infeasible("Invalid pickup or drop-off coordinates");
        }

        // Load the ride.
        Ride ride = rideRepository.findById(request.getRideId())
                .orElse(null);

        if (ride == null) {
            return infeasible("Ride not found");
        }

        // F7.5.1: evaluate live routes with complete remaining pickup/drop pairs.
        // F7.5.2: completed pickups establish onboard passengers.
        Coordinate origin = null;
        Set<UUID> onboard = new HashSet<>();
        List<RideStop> finished = List.of();
        List<RideStop> existingStops;
        if (ride.getStatus() == RideStatus.IN_PROGRESS) {
            var context = liveRouteContextService.load(request.getRideId()).orElse(null);
            if (context == null) return infeasible("Fresh live route context is required");
            origin = context.origin();
            existingStops = context.remainingStops();
            finished = context.finishedStops();
            Set<UUID> completedPickups = new HashSet<>();
            for (RideStop stop : finished) {
                if (stop.getStatus() == StopStatus.COMPLETED && stop.getStopType() == StopType.PICKUP)
                    completedPickups.add(stop.getBookingId());
            }
            for (RideStop stop : existingStops) {
                if (stop.getStopType() == StopType.DROP && completedPickups.contains(stop.getBookingId()))
                    onboard.add(stop.getBookingId());
            }
            if (finished.stream().anyMatch(stop -> request.getBookingId().equals(stop.getBookingId())))
                return infeasible("Booking already has finished stops");
        } else if (ride.getStatus() == RideStatus.ACCEPTED) {
            existingStops = rideStopRepository.findByRideIdOrderBySequenceAsc(request.getRideId());
        } else {
            return infeasible("Ride status does not permit route evaluation");
        }

        if (existingStops == null || existingStops.size() < (origin == null ? 2 : 1)) {
            return infeasible(
                    origin == null ? "At least two existing stops are required" : "At least one remaining stop is required"
            );
        }

        // Validate the original route before evaluating alternatives.
        if (!RouteOrderValidator.isPickupBeforeDrop(existingStops, onboard)) {
            return infeasible("Existing route has an invalid stop order");
        }

        // Available seats are unreserved seats, not current physical occupancy.
        // Every remaining drop represents one existing reserved passenger seat.
        long capacity = 0;
        if (origin != null) {
            if (ride.getRideType() != RideType.SHARED || ride.getAvailableSeats() == null
                    || ride.getAvailableSeats() < 0) {
                return infeasible("Live pooling requires a shared ride with valid seat inventory");
            }
            capacity = remainingCapacity(ride, existingStops);
            if (!RemainingRouteCapacityValidator.isFeasible(existingStops, onboard, capacity)) {
                return infeasible("Existing route has invalid passenger occupancy");
            }
        }

        // Create the proposed passenger's pickup and drop-off stops.
        RideStop newPickup = createStop(
                request.getBookingId(),
                StopType.PICKUP,
                request.getPickupLatitude(),
                request.getPickupLongitude()
        );

        RideStop newDrop = createStop(
                request.getBookingId(),
                StopType.DROP,
                request.getDropLatitude(),
                request.getDropLongitude()
        );

        // Generate all insertion candidates that preserve fixed stops.
        List<RouteInsertionCandidate> candidates =
                generateCandidates(existingStops, newPickup, newDrop, onboard);

        if (candidates.isEmpty()) {
            return infeasible("No valid insertion positions were found");
        }

        try {
            // Calculate the existing route's road distance and duration.
            RouteResult originalRoute = routeCalculationService.calculateRoute(
                    toCoordinates(existingStops, origin)
            );

            RouteInsertionCandidate bestCandidate = null;
            double minimumAdditionalDuration = Double.MAX_VALUE;
            double bestAdditionalDistance = 0.0;

            List<PassengerDetourResult> bestPassengerImpacts = List.of();
            double bestPickupWaitSeconds = 0.0;
            Map<String, Integer> rejectionCounts = new LinkedHashMap<>();

            // Evaluate each proposed route using OSRM.
            for (RouteInsertionCandidate candidate : candidates) {

                if (origin != null && !RemainingRouteCapacityValidator.isFeasible(
                        candidate.getProposedStops(), onboard, capacity)) {
                    rejectionCounts.merge("capacity", 1, Integer::sum);
                    continue;
                }

                RouteResult proposedRoute =
                        routeCalculationService.calculateRoute(
                                toCoordinates(candidate.getProposedStops(), origin)
                        );
                // Calculate the ETA changes experienced by every existing passenger.
                List<PassengerDetourResult> passengerImpacts =
                        calculatePassengerImpacts(
                                existingStops,
                                originalRoute,
                                candidate.getProposedStops(),
                                proposedRoute, origin != null, onboard
                        );

                double additionalDuration =
                        proposedRoute.getDurationSeconds()
                                - originalRoute.getDurationSeconds();

                double additionalDistance =
                        proposedRoute.getDistanceMeters()
                                - originalRoute.getDistanceMeters();

                // Calculate the new passenger's estimated pickup waiting time.
                double pickupWaitSeconds = calculatePickupWaitSeconds(
                        candidate.getPickupIndex() + (origin != null ? 1 : 0),
                        proposedRoute
                );


// Keep the existing constraints and record why candidates fail.
                String rejection = poolingRejection(additionalDistance,
                        originalRoute.getDistanceMeters(), pickupWaitSeconds, passengerImpacts);
                if (rejection != null) {
                    rejectionCounts.merge(rejection, 1, Integer::sum);
                    log.debug("Route candidate rejected: reason={}, pickupIndex={}, dropIndex={}, pickupWaitSeconds={}, additionalDistanceMeters={}, baselineDistanceMeters={}, maximumPassengerDelaySeconds={}",
                            rejection, candidate.getPickupIndex(), candidate.getDropIndex(),
                            pickupWaitSeconds, additionalDistance, originalRoute.getDistanceMeters(),
                            passengerImpacts.stream().mapToDouble(PassengerDetourResult::getMaximumDelaySeconds).max().orElse(0.0));
                    continue;
                }

                // Ignore routes that do not improve or preserve the baseline.
                // A negative additional duration is valid and represents a
                // shorter route after adding the new passenger's stops.
                if (additionalDuration < minimumAdditionalDuration) {
                    minimumAdditionalDuration = additionalDuration;
                    bestAdditionalDistance = additionalDistance;
                    bestCandidate = candidate;
                    bestPassengerImpacts = passengerImpacts;
                    bestPickupWaitSeconds = pickupWaitSeconds;

                }

            }



            if (bestCandidate == null) {
                log.warn("Route insertion failed: candidates={}, rejections={}, pickupWaitLimitSeconds={}, passengerDelayLimitSeconds={}, detourLimit={}",
                        candidates.size(), rejectionCounts, maxPickupWaitSeconds, maxPassengerDelaySeconds, maxRouteDetourPercentage);
                return infeasible(
                        "Unable to calculate a valid proposed route"
                );
            }

            List<RideStop> fullProposal = new ArrayList<>(finished);
            fullProposal.addAll(bestCandidate.getProposedStops());
            return new RouteInsertionResult(
                    true,
                    "A valid route insertion was found",
                    bestAdditionalDistance,
                    minimumAdditionalDuration,
                    fullProposal,
                    bestCandidate.getPickupIndex() + finished.size(),
                    bestCandidate.getDropIndex() + finished.size(),
                    bestPickupWaitSeconds,
                    bestPassengerImpacts
            );
        } catch (RoutingException exception) {
            return infeasible(
                    "Route evaluation failed: " + exception.getMessage()
            );
        }
    }

    /**
     * Generates valid pickup/drop-off insertion candidates.
     * The original route is never modified.
     */
    public List<RouteInsertionCandidate> generateCandidates(
            List<RideStop> existingStops,
            RideStop newPickup,
            RideStop newDrop
    ) {
        return generateCandidates(existingStops, newPickup, newDrop, Set.of());
    }

    private List<RouteInsertionCandidate> generateCandidates(List<RideStop> existingStops,
            RideStop newPickup, RideStop newDrop, Set<UUID> onboard) {
        if (existingStops == null || newPickup == null || newDrop == null) {
            throw new IllegalArgumentException(
                    "Existing stops, pickup and drop-off cannot be null"
            );
        }

        if (newPickup.getBookingId() == null
                || !newPickup.getBookingId().equals(newDrop.getBookingId())) {
            throw new IllegalArgumentException(
                    "New pickup and drop-off must belong to the same booking"
            );
        }

        if (newPickup.getId() != null
                && newPickup.getId().equals(newDrop.getId())) {
            throw new IllegalArgumentException(
                    "Pickup and drop-off must have different IDs"
            );
        }

        if (newPickup.getStatus() != StopStatus.PENDING
                || newDrop.getStatus() != StopStatus.PENDING) {
            throw new IllegalArgumentException(
                    "New stops must have PENDING status"
            );
        }

        for (RideStop stop : existingStops) {
            if (stop == null || stop.getStatus() == null) {
                throw new IllegalArgumentException(
                        "Existing stops and their statuses cannot be null"
                );
            }
        }

        if (!RouteOrderValidator.isPickupBeforeDrop(existingStops, onboard)) {
            return List.of();
        }

        List<StopStatus> stopStatuses = existingStops.stream()
                .map(RideStop::getStatus)
                .toList();

        List<int[]> positions =
                RouteInsertionUtils.generateCrossSegmentInsertionPositions(
                        existingStops.size()
                );

        List<RouteInsertionCandidate> candidates = new ArrayList<>();

        for (int[] position : positions) {
            int pickupIndex = position[0];
            int dropIndex = position[1];

            if (!RouteInsertionUtils.areInsertionsAfterFixedStops(
                    stopStatuses, pickupIndex, dropIndex
            )) {
                continue;
            }

            List<RideStop> proposedStops = new ArrayList<>(existingStops);

            // Insert pickup first; dropIndex refers to the final route.
            proposedStops.add(pickupIndex, newPickup);
            proposedStops.add(dropIndex, newDrop);

            if (RouteOrderValidator.isPickupBeforeDrop(proposedStops, onboard)
                    && preservesFixedStops(existingStops, proposedStops)) {

                candidates.add(new RouteInsertionCandidate(
                        proposedStops,
                        pickupIndex,
                        dropIndex
                ));
            }
        }

        return candidates;
    }

    /**
     * Converts ordered ride stops into OSRM coordinates.
     * Coordinate constructor order is longitude, latitude.
     */
    private List<Coordinate> toCoordinates(List<RideStop> stops, Coordinate origin) {
        List<Coordinate> coordinates = new ArrayList<>();
        if (origin != null) coordinates.add(origin);
        coordinates.addAll(stops.stream()
                .map(stop -> new Coordinate(
                        stop.getLongitude(),
                        stop.getLatitude()
                ))
                .toList());
        return coordinates;
    }

    /**
     * Creates a pending pickup or drop-off stop for a proposed booking.
     */
    private RideStop createStop(
            UUID bookingId,
            StopType stopType,
            double latitude,
            double longitude
    ) {
        RideStop stop = new RideStop();
        stop.setBookingId(bookingId);
        stop.setStopType(stopType);
        stop.setLatitude(latitude);
        stop.setLongitude(longitude);
        stop.setStatus(StopStatus.PENDING);
        return stop;
    }

    /**
     * Validates latitude and longitude ranges.
     */
    private boolean isValidCoordinate(double latitude, double longitude) {
        return Double.isFinite(latitude)
                && Double.isFinite(longitude)
                && latitude >= -90.0
                && latitude <= 90.0
                && longitude >= -180.0
                && longitude <= 180.0;
    }

    /**
     * Ensures existing fixed stops retain their original order.
     */
    private boolean preservesFixedStops(
            List<RideStop> originalStops,
            List<RideStop> proposedStops
    ) {
        List<RideStop> originalFixedStops = originalStops.stream()
                .filter(stop ->
                        RouteInsertionUtils.isFixedStop(stop.getStatus()))
                .toList();

        List<RideStop> proposedFixedStops = proposedStops.stream()
                .filter(stop ->
                        RouteInsertionUtils.isFixedStop(stop.getStatus()))
                .toList();

        if (originalFixedStops.size() != proposedFixedStops.size()) {
            return false;
        }

        for (int i = 0; i < originalFixedStops.size(); i++) {
            RideStop original = originalFixedStops.get(i);
            RideStop proposed = proposedFixedStops.get(i);

            if (original.getId() != null) {
                if (!original.getId().equals(proposed.getId())) {
                    return false;
                }
            } else if (original != proposed) {
                return false;
            }
        }

        return true;
    }

    /**
     * Creates a standard infeasible result without a proposed route.
     */
    private RouteInsertionResult infeasible(String reason) {
        return new RouteInsertionResult(
                false,
                reason,
                0.0,
                0.0,
                List.of(),
                -1,
                -1
        );
    }

    public RouteInsertionResult validateStopOrder(
            List<RideStop> proposedStops
    ) {
        boolean valid =
                RouteOrderValidator.isPickupBeforeDrop(proposedStops);

        if (!valid) {
            return new RouteInsertionResult(
                    false,
                    "Invalid route: pickup must precede drop-off for every booking",
                    0.0,
                    0.0,
                    List.of(), -1, -1
            );
        }

        return new RouteInsertionResult(
                true,
                "Stop order is valid",
                0.0,
                0.0,
                List.of(), -1, -1
        );
    }


    /**
     * Calculates the original and proposed pickup/drop-off ETAs for
     * every existing passenger.
     *
     * ETAs are cumulative OSRM leg durations measured from the
     * beginning of the evaluated route.
     */
    private List<PassengerDetourResult> calculatePassengerImpacts(
            List<RideStop> originalStops,
            RouteResult originalRoute,
            List<RideStop> proposedStops,
            RouteResult proposedRoute, boolean liveOrigin, Set<UUID> onboard
    ) {
        Map<String, Double> originalEtas =
                calculateStopEtas(originalStops, originalRoute, liveOrigin);

        Map<String, Double> proposedEtas =
                calculateStopEtas(proposedStops, proposedRoute, liveOrigin);

        Set<UUID> existingBookingIds = new HashSet<>();

        for (RideStop stop : originalStops) {
            existingBookingIds.add(stop.getBookingId());
        }

        List<PassengerDetourResult> impacts = new ArrayList<>();

        for (UUID bookingId : existingBookingIds) {

            double originalPickup = onboard.contains(bookingId) ? 0.0 : getEta(
                    originalEtas, bookingId, StopType.PICKUP
            );

            double proposedPickup = onboard.contains(bookingId) ? 0.0 : getEta(
                    proposedEtas, bookingId, StopType.PICKUP
            );

            double originalDrop = getEta(
                    originalEtas, bookingId, StopType.DROP
            );

            double proposedDrop = getEta(
                    proposedEtas, bookingId, StopType.DROP
            );

            double pickupDelay = proposedPickup - originalPickup;
            double dropDelay = proposedDrop - originalDrop;

            // Negative delay means the passenger arrives earlier.
            double maximumDelay = Math.max(
                    0.0,
                    Math.max(pickupDelay, dropDelay)
            );

            impacts.add(new PassengerDetourResult(
                    bookingId,
                    originalPickup,
                    proposedPickup,
                    pickupDelay,
                    originalDrop,
                    proposedDrop,
                    dropDelay,
                    maximumDelay
            ));
        }

        return impacts;
    }

    /**
     * Calculates cumulative arrival times at each stop using OSRM legs.
     *
     * For N stops, OSRM must return exactly N - 1 legs.
     */
    private Map<String, Double> calculateStopEtas(
            List<RideStop> stops,
            RouteResult route, boolean liveOrigin
    ) {
        List<RouteLegResult> legs = route.getLegs();

        if (legs == null || legs.size() != stops.size() - (liveOrigin ? 0 : 1)) {
            throw new RoutingException(
                    "OSRM did not return valid duration data for every route segment"
            );
        }

        Map<String, Double> etas = new HashMap<>();

        double cumulativeDuration = 0.0;
        if (liveOrigin) {
            cumulativeDuration = legs.get(0).getDurationSeconds();
            if (!Double.isFinite(cumulativeDuration) || cumulativeDuration < 0)
                throw new RoutingException("Invalid live-origin leg duration");
        }

        // The first stop is the route's starting point.
        for (int i = 0; i < stops.size(); i++) {

            RideStop stop = stops.get(i);

            if (stop.getBookingId() == null || stop.getStopType() == null) {
                throw new RoutingException(
                        "Route contains a stop without booking or stop type"
                );
            }

            String key = createStopKey(
                    stop.getBookingId(), stop.getStopType()
            );

            etas.put(key, cumulativeDuration);

            // Add the next road segment's travel duration.
            int legIndex = i + (liveOrigin ? 1 : 0);
            if (legIndex < legs.size()) {
                double legDuration = legs.get(legIndex).getDurationSeconds();

                if (!Double.isFinite(legDuration) || legDuration < 0.0) {
                    throw new RoutingException(
                            "OSRM returned an invalid route-leg duration"
                    );
                }

                cumulativeDuration += legDuration;
            }
        }

        return etas;
    }

    /**
     * Retrieves the ETA associated with a particular booking and stop type.
     */
    private double getEta(
            Map<String, Double> etas,
            UUID bookingId,
            StopType stopType
    ) {
        Double eta = etas.get(createStopKey(bookingId, stopType));

        if (eta == null) {
            throw new RoutingException(
                    "Missing ETA for booking " + bookingId
                            + " and stop type " + stopType
            );
        }

        return eta;
    }

    /**
     * Creates a stable key for identifying a booking's pickup or drop-off.
     */
    private String createStopKey(UUID bookingId, StopType stopType) {
        return bookingId + ":" + stopType.name();
    }


    /**
     * Calculates the estimated time required to reach the new passenger's
     * pickup location from the beginning of the evaluated route.
     *
     * The pickup index is its position in the final proposed route.
     */
    private double calculatePickupWaitSeconds(
            int pickupIndex,
            RouteResult proposedRoute
    ) {
        List<RouteLegResult> legs = proposedRoute.getLegs();

        if (pickupIndex < 0 || pickupIndex > legs.size()) {
            throw new RoutingException("Invalid pickup insertion index");
        }

        double pickupWaitSeconds = 0.0;

        // Sum travel durations of all road segments before the pickup.
        for (int i = 0; i < pickupIndex; i++) {
            double duration = legs.get(i).getDurationSeconds();

            if (!Double.isFinite(duration) || duration < 0) {
                throw new RoutingException(
                        "Invalid OSRM duration while calculating pickup ETA"
                );
            }

            pickupWaitSeconds += duration;
        }

        return pickupWaitSeconds;
    }


    /**
     * Validates the proposed route against the pooling constraints.
     */
    private boolean satisfiesPoolingConstraints(
            double additionalDistance,
            double originalDistance,
            double pickupWaitSeconds,
            List<PassengerDetourResult> passengerImpacts
    ) {
        return poolingRejection(additionalDistance, originalDistance, pickupWaitSeconds, passengerImpacts) == null;
    }

    String poolingRejection(double additionalDistance, double originalDistance,
                            double pickupWaitSeconds, List<PassengerDetourResult> passengerImpacts) {
        if (pickupWaitSeconds > maxPickupWaitSeconds) return "pickup_wait";
        if (passengerImpacts.stream().anyMatch(impact -> impact.getMaximumDelaySeconds() > maxPassengerDelaySeconds))
            return "passenger_delay";
        if (!Double.isFinite(additionalDistance) || !Double.isFinite(originalDistance)
                || originalDistance < 0 || !Double.isFinite(pickupWaitSeconds)) return "invalid_metrics";
        if (originalDistance == 0) return additionalDistance <= 0 ? null : "route_detour";
        return Math.max(0.0, additionalDistance) / originalDistance <= maxRouteDetourPercentage
                ? null : "route_detour";
    }
}
