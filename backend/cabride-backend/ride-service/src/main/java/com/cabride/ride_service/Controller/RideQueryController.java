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
    public record HistoryEntry(UUID id, UUID rideId, String status, RideType rideType,
                               Double pickupLat, Double pickupLon, Double destinationLat, Double destinationLon,
                               java.time.LocalDateTime createdAt, java.time.LocalDateTime updatedAt,
                               java.math.BigDecimal finalFare) {}
    @GetMapping("/api/rides/history")
    @PreAuthorize("hasAnyRole('CUSTOMER','DRIVER')")
    public List<HistoryEntry> history(Authentication auth, @RequestHeader("Authorization") String token) {
        List<HistoryEntry> result;
        if (access.isDriver(auth)) {
            result = rides.findByDriverIdAndStatusIn(access.driverId(auth, token), List.of(RideStatus.COMPLETED, RideStatus.CANCELLED))
                    .stream().map(r -> new HistoryEntry(r.getId(), r.getId(), r.getStatus().name(), r.getRideType(),
                            r.getPickupLatitude(), r.getPickupLongitude(), r.getDestinationLatitude(), r.getDestinationLongitude(),
                            r.getCreatedAt(), r.getUpdatedAt(), null)).toList();
        } else {
            result = bookings.findByPassengerIdAndStatusIn(UUID.fromString(auth.getName()), List.of(BookingStatus.COMPLETED, BookingStatus.CANCELLED))
                    .stream().map(b -> new HistoryEntry(b.getId(), b.getRideId(), b.getStatus().name(), access.ride(b.getRideId()).getRideType(),
                            b.getPickupLat(), b.getPickupLon(), b.getDropLat(), b.getDropLon(), b.getCreatedAt(), b.getUpdatedAt(),
                            b.getStatus() == BookingStatus.COMPLETED ? b.getFare() : null)).toList();
        }
        return result.stream().sorted(Comparator.comparing(HistoryEntry::updatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(HistoryEntry::id)).toList();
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
        var request = requests.findByIdAndPassengerId(requestId, UUID.fromString(auth.getName())).orElseThrow(RideAccessService::denied);
        if (request.getRideType() != RideType.SHARED || request.getStatus() != RideRequestStatus.REQUESTED) return List.of();
        // Discovery only: ongoing rides are still not bookable.
        return matching.findMatchingRides(new MatchRideRequest(requestId));
    }
    public record IncomingRequest(UUID id, Double pickupLat, Double pickupLon, Double destinationLat, Double destinationLon, RideType rideType) {}
    @GetMapping("/api/ride-requests/incoming")
    @PreAuthorize("hasRole('DRIVER')")
    public List<IncomingRequest> incoming(Authentication auth, @RequestHeader("Authorization") String token) {
        UUID driverId = access.driverId(auth, token);
        if (rides.existsByDriverIdAndStatusIn(driverId, List.of(RideStatus.ACCEPTED, RideStatus.IN_PROGRESS))
                || requests.existsByAcceptedDriverIdAndStatus(driverId, RideRequestStatus.DRIVER_ACCEPTED)) return List.of();
        return requests.findByStatus(RideRequestStatus.REQUESTED).stream().limit(100)
                .map(r -> new IncomingRequest(r.getId(), r.getPickupLat(), r.getPickupLon(), r.getDestinationLat(), r.getDestinationLon(), r.getRideType())).toList();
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
