package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Dto.Request.MatchRideRequest;
import com.cabride.ride_service.Dto.Response.MatchRideResponse;
import com.cabride.ride_service.Entity.Ride;
import com.cabride.ride_service.Entity.RideBooking;
import com.cabride.ride_service.Entity.RideRequest;
import com.cabride.ride_service.Enums.BookingStatus;
import com.cabride.ride_service.Enums.RideRequestStatus;
import com.cabride.ride_service.Enums.RideStatus;
import com.cabride.ride_service.Enums.RideType;
import com.cabride.ride_service.Exception.ResourceNotFoundException;
import com.cabride.ride_service.Repository.RideBookingRepository;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideRequestRepository;
import com.cabride.ride_service.Service.GeoUtils;
import com.cabride.ride_service.Service.RideMatchingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cabride.ride_service.Service.RouteInsertionService;
import com.cabride.ride_service.Dto.Request.RouteInsertionRequest;
import com.cabride.ride_service.Dto.Response.RouteInsertionResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RideMatchingServiceImpl implements RideMatchingService {

    // Maximum straight-line distance between existing ride pickup
// and the new passenger's pickup.
    private static final double MAX_PICKUP_DISTANCE_KM = 5.0;
    // Maximum straight-line distance between destination locations.
    private static final double MAX_DESTINATION_DISTANCE_KM = 5.0;
    // Maximum allowed angular difference between two journey directions.
    private static final double MAX_BEARING_DIFFERENCE = 45.0;

    private final RideRepository rideRepository;
    private final RideRequestRepository rideRequestRepository;
    private final RideBookingRepository rideBookingRepository;
    private final RouteInsertionService routeInsertionService;
    private final com.cabride.ride_service.Repository.RouteChangeProposalRepository proposalRepository;

    @org.springframework.beans.factory.annotation.Value("${cabride.route-consent.ongoing-activation-enabled:false}")
    private boolean ongoingActivationEnabled;

    @Override
    @Transactional(readOnly = true)
    public List<MatchRideResponse> findMatchingRides(MatchRideRequest matchRequest) {

        RideRequest rideRequest = rideRequestRepository
                .findById(matchRequest.getRideRequestId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Ride Request not found"
                ));

        if (rideRequest.getStatus() != RideRequestStatus.REQUESTED) {
            throw new IllegalStateException(
                    "Only requested rides can be matched"
            );
        }

        if (rideRequest.getRideType() != RideType.SHARED
                || rideBookingRepository.existsByRideRequestId(rideRequest.getId())) {
            return List.of();
        }

        List<Ride> candidateRides = rideRepository.findByRideTypeAndStatusInAndAvailableSeatsGreaterThan(
                RideType.SHARED,
                List.of(RideStatus.ACCEPTED),
                0
        );

        // Only retrieve bookings that can still represent an active commitment.
        List<RideBooking> passengerBookings =
                rideBookingRepository.findByPassengerIdAndStatusIn(
                        rideRequest.getPassengerId(),
                        List.of(
                                BookingStatus.REQUESTED,
                                BookingStatus.DRIVER_ACCEPTED,
                                BookingStatus.PASSENGER_CONFIRMED,
                                BookingStatus.PENDING_APPROVAL,
                                BookingStatus.CONFIRMED
                        )
                );

// Collect ride IDs where the passenger already has an active booking.
        List<UUID> excludedRideIds = passengerBookings.stream()
                .map(RideBooking::getRideId)
                .toList();


        // Remove rides where this passenger already has an active booking.
        List<Ride> eligibleRides = candidateRides.stream()
                .filter(ride -> ride.getStatus() == RideStatus.ACCEPTED)
                .filter(ride -> !excludedRideIds.contains(ride.getId()))
                .toList();

        // Reject rides with invalid pickup or destination coordinates.
        List<Ride> validCoordinateRides = eligibleRides.stream()
                .filter(ride ->
                        GeoUtils.isValidCoordinate(
                                ride.getPickupLatitude(),
                                ride.getPickupLongitude()
                        )
                                && GeoUtils.isValidCoordinate(
                                ride.getDestinationLatitude(),
                                ride.getDestinationLongitude()
                        )
                )
                .toList();

// Validate the new passenger's requested locations.
        if (!GeoUtils.isValidCoordinate(
                rideRequest.getPickupLat(),
                rideRequest.getPickupLon()
        ) || !GeoUtils.isValidCoordinate(
                rideRequest.getDestinationLat(),
                rideRequest.getDestinationLon()
        )) {
            throw new IllegalArgumentException("Invalid ride request coordinates");
        }

        // Keep rides whose pickup locations are within the allowed radius.
        List<Ride> pickupCompatibleRides = validCoordinateRides.stream()
                .filter(ride -> GeoUtils.calculateDistance(
                        ride.getPickupLatitude(),
                        ride.getPickupLongitude(),
                        rideRequest.getPickupLat(),
                        rideRequest.getPickupLon()
                ) <= MAX_PICKUP_DISTANCE_KM)
                .toList();

        // Keep rides whose destinations are within the allowed radius.
        List<Ride> destinationCompatibleRides = pickupCompatibleRides.stream()
                .filter(ride -> GeoUtils.calculateDistance(
                        ride.getDestinationLatitude(),
                        ride.getDestinationLongitude(),
                        rideRequest.getDestinationLat(),
                        rideRequest.getDestinationLon()
                ) <= MAX_DESTINATION_DISTANCE_KM)
                .toList();

        // Keep rides travelling in a direction compatible with the passenger.
        List<Ride> directionCompatibleRides = destinationCompatibleRides.stream()
                .filter(ride -> {

                    double existingRideBearing = GeoUtils.calculateBearing(
                            ride.getPickupLatitude(),
                            ride.getPickupLongitude(),
                            ride.getDestinationLatitude(),
                            ride.getDestinationLongitude()
                    );

                    double passengerBearing = GeoUtils.calculateBearing(
                            rideRequest.getPickupLat(),
                            rideRequest.getPickupLon(),
                            rideRequest.getDestinationLat(),
                            rideRequest.getDestinationLon()
                    );

                    double bearingDifference = GeoUtils.calculateBearingDifference(
                            existingRideBearing,
                            passengerBearing
                    );

                    return bearingDifference <= MAX_BEARING_DIFFERENCE;
                })
                .toList();

        // Keep only rides that have at least one available passenger seat.
        List<Ride> seatCompatibleRides = directionCompatibleRides.stream()
                .filter(ride -> ride.getAvailableSeats() != null)
                .filter(ride -> ride.getAvailableSeats() > 0)
                .toList();

        // Rank compatible rides by their calculated compatibility score.
        List<Ride> rankedRides = seatCompatibleRides.stream()
                .sorted(Comparator.comparingDouble(
                        (Ride ride) -> calculateRideScore(ride, rideRequest)
                ).reversed())
                .toList();

// Convert ranked candidates into response objects.
        List<MatchRideResponse> matches = new ArrayList<>(rankedRides.stream()
                .filter(ride -> feasible(ride, rideRequest))
                .map(this::mapToResponse).toList());

        // Live rides use road-route feasibility, not their historical pickup or
        // unreserved seat count. A full vehicle may free a seat before pickup.
        if (!ongoingActivationEnabled) return List.copyOf(matches);
        record LiveMatch(Ride ride, RouteInsertionResult result) {}
        List<LiveMatch> liveMatches = new ArrayList<>();
        for (Ride ride : rideRepository.findByRideTypeAndStatus(RideType.SHARED, RideStatus.IN_PROGRESS)) {
            if (ride.getStatus() != RideStatus.IN_PROGRESS || ride.getRideType() != RideType.SHARED
                    || excludedRideIds.contains(ride.getId()) || ride.getAvailableSeats() == null
                    || ride.getAvailableSeats() < 0) continue;
            if (!proposalRepository.findByRideIdAndStatusIn(ride.getId(), List.of(
                    com.cabride.ride_service.Enums.RouteChangeProposalStatus.PENDING)).isEmpty()) continue;
            // Temporary identity only; no booking or route is persisted.
            RouteInsertionResult result = routeInsertionService.evaluateInsertion(new RouteInsertionRequest(
                    ride.getId(), UUID.randomUUID(), rideRequest.getPickupLat(), rideRequest.getPickupLon(),
                    rideRequest.getDestinationLat(), rideRequest.getDestinationLon()));
            if (result != null && result.isFeasible()) liveMatches.add(new LiveMatch(ride, result));
        }
        liveMatches.sort(Comparator.comparingDouble((LiveMatch match) -> match.result().getPickupWaitSeconds())
                .thenComparingDouble(match -> match.result().getAdditionalDurationSeconds())
                .thenComparing(match -> match.ride().getId()));
        liveMatches.forEach(match -> matches.add(mapToResponse(match.ride())));
        return List.copyOf(matches);

    }

    private boolean feasible(Ride ride, RideRequest request) {
        RouteInsertionResult result = routeInsertionService.evaluateInsertion(new RouteInsertionRequest(
                ride.getId(), UUID.randomUUID(), request.getPickupLat(), request.getPickupLon(),
                request.getDestinationLat(), request.getDestinationLon()));
        return result != null && result.isFeasible();
    }

    /**
     * Calculates the compatibility score for an existing ride
     * against a new passenger's ride request.
     */
    private double calculateRideScore(Ride ride, RideRequest rideRequest) {

        // Calculate pickup proximity.
        double pickupDistance = GeoUtils.calculateDistance(
                ride.getPickupLatitude(),
                ride.getPickupLongitude(),
                rideRequest.getPickupLat(),
                rideRequest.getPickupLon()
        );

        // Calculate destination proximity.
        double destinationDistance = GeoUtils.calculateDistance(
                ride.getDestinationLatitude(),
                ride.getDestinationLongitude(),
                rideRequest.getDestinationLat(),
                rideRequest.getDestinationLon()
        );

        // Calculate journey direction compatibility.
        double existingRideBearing = GeoUtils.calculateBearing(
                ride.getPickupLatitude(),
                ride.getPickupLongitude(),
                ride.getDestinationLatitude(),
                ride.getDestinationLongitude()
        );

        double passengerBearing = GeoUtils.calculateBearing(
                rideRequest.getPickupLat(),
                rideRequest.getPickupLon(),
                rideRequest.getDestinationLat(),
                rideRequest.getDestinationLon()
        );

        double bearingDifference = GeoUtils.calculateBearingDifference(
                existingRideBearing,
                passengerBearing
        );

        return calculateCompatibilityScore(
                pickupDistance,
                destinationDistance,
                bearingDifference
        );
    }

    /**
     * Calculates a compatibility score for a candidate ride.
     *
     * Higher scores indicate better geographic and directional compatibility.
     */
    private double calculateCompatibilityScore(
            double pickupDistance,
            double destinationDistance,
            double bearingDifference) {

        // Normalize each factor to a score between 0 and 1.
        double pickupScore = Math.max(0, Math.min(1,
                1 - (pickupDistance / MAX_PICKUP_DISTANCE_KM)));

        double destinationScore = Math.max(0, Math.min(1,
                1 - (destinationDistance / MAX_DESTINATION_DISTANCE_KM)));

        double directionScore = Math.max(0, Math.min(1,
                1 - (bearingDifference / MAX_BEARING_DIFFERENCE)));

        // Combine the normalized factors using their respective weights.
        return (pickupScore * 40)
                + (destinationScore * 30)
                + (directionScore * 30);
    }

    private MatchRideResponse mapToResponse(Ride ride) {
        return MatchRideResponse.builder()
                .rideId(ride.getId())
                .driverId(ride.getDriverId())
                .rideType(ride.getRideType())
                .rideStatus(ride.getStatus())
                .availableSeats(ride.getAvailableSeats())
                .pickupLatitude(ride.getPickupLatitude())
                .pickupLongitude(ride.getPickupLongitude())
                .destinationLatitude(ride.getDestinationLatitude())
                .destinationLongitude(ride.getDestinationLongitude())
                .build();
    }
}