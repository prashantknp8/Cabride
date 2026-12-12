package com.cabride.ride_service.Controller;

import com.cabride.ride_service.Dto.Request.MatchRideRequest;
import com.cabride.ride_service.Dto.Response.*;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequiredArgsConstructor
public class RideQueryController {
    private final RideAccessService access;
    private final RideRepository rides;
    private final RideBookingRepository bookings;
    private final RideRequestRepository requests;
    private final RideStopRepository stops;
    private final PassengerConsentRepository consents;
    private final RouteChangeProposalRepository proposals;
    private final RouteChangeProposalStopRepository proposalStops;
    private final RideMatchingService matching;
    private final RideStopService stopService;
    private final RouteChangeProposalService proposalService;

    @GetMapping("/api/rides/{rideId}")
    public Ride details(@PathVariable UUID rideId, Authentication auth, @RequestHeader("Authorization") String token) {
        return access.requireMember(rideId, auth, token);
    }
    @GetMapping("/api/rides/active")
    public List<Ride> active(Authentication auth, @RequestHeader("Authorization") String token) {
        if (access.isDriver(auth)) return rides.findByDriverIdAndStatusIn(access.driverId(auth, token), RideAccessService.ACTIVE);
        return bookings.findByPassengerIdAndStatusIn(UUID.fromString(auth.getName()), List.of(BookingStatus.CONFIRMED))
                .stream().map(RideBooking::getRideId).distinct().map(access::ride)
                .filter(r -> RideAccessService.ACTIVE.contains(r.getStatus())).toList();
    }
    @GetMapping("/api/rides/{rideId}/stops")
    public List<RideStop> stops(@PathVariable UUID rideId, Authentication auth, @RequestHeader("Authorization") String token) {
        access.requireMember(rideId, auth, token);
        return stopService.getRideStops(rideId);
    }
    public record StopUpdate(@NotNull StopStatus status) {}
    @PatchMapping("/api/rides/{rideId}/stops/{stopId}")
    @PreAuthorize("hasRole('DRIVER')")
    public RideStop updateStop(@PathVariable UUID rideId, @PathVariable UUID stopId, @Valid @RequestBody StopUpdate update,
                               Authentication auth, @RequestHeader("Authorization") String token) {
        access.requireMember(rideId, auth, token);
        if (!stops.findById(stopId).map(s -> rideId.equals(s.getRideId())).orElse(false)) throw RideAccessService.denied();
        return stopService.updateStopStatus(stopId, update.status());
    }
    @GetMapping("/api/ride-requests/{requestId}/matches")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<MatchRideResponse> matches(@PathVariable UUID requestId, Authentication auth) {
        if (requests.findByIdAndPassengerId(requestId, UUID.fromString(auth.getName())).isEmpty()) throw RideAccessService.denied();
        // Ongoing rides are not bookable until the on-trip insertion phase is implemented.
        return matching.findMatchingRides(new MatchRideRequest(requestId)).stream()
                .filter(r -> r.getRideStatus() == RideStatus.ACCEPTED).toList();
    }
    public record IncomingRequest(UUID id, Double pickupLat, Double pickupLon, Double destinationLat, Double destinationLon) {}
    @GetMapping("/api/ride-requests/incoming")
    @PreAuthorize("hasRole('DRIVER')")
    public List<IncomingRequest> incoming(Authentication auth, @RequestHeader("Authorization") String token) {
        access.driverId(auth, token);
        return requests.findByStatus(RideRequestStatus.REQUESTED).stream().limit(100)
                .map(r -> new IncomingRequest(r.getId(), r.getPickupLat(), r.getPickupLon(), r.getDestinationLat(), r.getDestinationLon())).toList();
    }
    @GetMapping("/api/route-change-proposals/pending")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<RouteChangeProposalResponse> pending(Authentication auth) {
        return consents.findByPassengerIdAndStatus(UUID.fromString(auth.getName()), PassengerConsentStatus.PENDING)
                .stream().map(PassengerConsent::getProposalId).distinct().map(proposals::findById)
                .flatMap(Optional::stream).filter(p -> p.getStatus() == RouteChangeProposalStatus.PENDING && p.getExpiresAt().isAfter(java.time.LocalDateTime.now()))
                .map(p -> proposalService.getProposal(p.getId())).toList();
    }
    public record RoutePreview(RouteChangeProposalResponse proposal, List<RideStop> currentStops,
                               List<RouteChangeProposalStop> proposedStops, long approved, long required) {}
    @GetMapping("/api/route-change-proposals/{proposalId}/preview")
    public RoutePreview preview(@PathVariable UUID proposalId, Authentication auth, @RequestHeader("Authorization") String token) {
        var proposal = access.requireProposal(proposalId, auth, token);
        var votes = consents.findByProposalId(proposalId);
        return new RoutePreview(proposalService.getProposal(proposalId), stopService.getRideStops(proposal.getRideId()),
                proposalStops.findByProposalIdOrderBySequenceAsc(proposalId),
                votes.stream().filter(v -> v.getStatus() == PassengerConsentStatus.APPROVED).count(), votes.size());
    }
}
