package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Service.RideLifecycleEvents;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent.Type;
import com.cabride.ride_service.Client.DriverClient;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Enums.StopType;
import com.cabride.ride_service.Exception.InvalidRideStatusException;
import com.cabride.ride_service.Exception.ResourceNotFoundException;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideStopRepository;
import com.cabride.ride_service.Service.RideService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;


@Service
@RequiredArgsConstructor
public class RideServiceImpl implements RideService {
    private final RideLifecycleEvents lifecycleEvents;
    private final com.cabride.ride_service.Pricing.RideFareLedger fareLedger;
    private final RideRepository rideRepository;
    private final DriverClient driverClient;
    private final RideStopRepository rideStopRepository;
    private final RideBookingRepository rideBookingRepository;


    private final RideRequestRepository rideRequestRepository;
    private final RouteChangeProposalRepository proposalRepository;
    private final PassengerConsentRepository consentRepository;

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void cancelRide(UUID rideId, UUID driverId, String token) {
        rideRequestRepository.lockDriverAssignment(driverId.toString());
        Ride ride = rideRepository.findByIdForUpdate(rideId)
                .orElseThrow(() -> new ResourceNotFoundException("Ride not found"));
        if (!driverId.equals(ride.getDriverId())) {
            throw new org.springframework.security.access.AccessDeniedException("Not the assigned driver");
        }
        if (ride.getStatus() != RideStatus.ACCEPTED) {
            throw new InvalidRideStatusException("Only accepted rides can be cancelled");
        }
        List<RideBooking> bookings = rideBookingRepository.findByRideId(rideId);
        List<RideStop> stops = rideStopRepository.findByRideIdOrderBySequenceAsc(rideId);
        if (stops.stream().anyMatch(s -> s.getStatus() == StopStatus.COMPLETED || s.getStatus() == StopStatus.ARRIVED)
                || bookings.stream().anyMatch(b -> b.getStatus() == BookingStatus.COMPLETED)) {
            throw new InvalidRideStatusException("Ride already has passenger journey progress");
        }
        lifecycleEvents.ride(Type.RIDE_CANCELLED, ride);
        for (RouteChangeProposal proposal : proposalRepository.findByRideIdAndStatusIn(rideId, List.of(RouteChangeProposalStatus.PENDING))) {
            proposal.setStatus(RouteChangeProposalStatus.SUPERSEDED);
            proposalRepository.save(proposal);
            Set<UUID> recipients = new HashSet<>();
            for (PassengerConsent consent : consentRepository.findByProposalId(proposal.getId())) {
                recipients.add(consent.getPassengerId());
            }
            lifecycleEvents.proposal(Type.PROPOSAL_SUPERSEDED, ride, proposal, recipients, true);
        }
        for (RideBooking booking : bookings) {
            if (booking.getStatus() == BookingStatus.CANCELLED || booking.getStatus() == BookingStatus.REJECTED) continue;
            booking.setStatus(BookingStatus.CANCELLED);
            rideBookingRepository.save(booking);
            RideRequest request = rideRequestRepository.findById(booking.getRideRequestId())
                    .orElseThrow(() -> new ResourceNotFoundException("Associated request not found"));
            request.setStatus(RideRequestStatus.CANCELLED);
            rideRequestRepository.save(request);
            lifecycleEvents.booking(Type.BOOKING_CANCELLED, ride, booking);
        }
        for (RideStop stop : stops) {
            if (stop.getStatus() == StopStatus.PENDING) stop.setStatus(StopStatus.SKIPPED);
        }
        rideStopRepository.saveAll(stops);
        ride.setStatus(RideStatus.CANCELLED);
        rideRepository.saveAndFlush(ride);
        if (!rideRepository.existsByDriverIdAndStatusIn(driverId, List.of(RideStatus.ACCEPTED, RideStatus.IN_PROGRESS))
                && !rideRequestRepository.existsByAcceptedDriverIdAndStatus(driverId, RideRequestStatus.DRIVER_ACCEPTED)) {
            var driver = driverClient.getMyDriverProfile(token);
            if ("RESERVED".equals(driver.getStatus())) driverClient.releaseDriver(driverId, token);
            else if (!"AVAILABLE".equals(driver.getStatus())) {
                throw new InvalidRideStatusException("Unexpected driver status; cancellation requires reconciliation");
            }
        }
    }

    @Override
    @Transactional
    public void startRide(UUID rideId, UUID driverId,String token) {
        Ride ride=rideRepository.findByIdForUpdate(rideId)
                .orElseThrow(()-> new ResourceNotFoundException(
                        "Ride not found"
                ));

        if(!ride.getDriverId().equals(driverId)){
            throw new InvalidRideStatusException("You are not authorized to start this ride");
        }
        if(ride.getStatus()!= RideStatus.ACCEPTED){
            throw new InvalidRideStatusException(
                    "Only accepted rides can be started"
            );
        }
        validateRideStops(rideId);
        fareLedger.initialize(ride);

        // Update Driver Service: RESERVED -> ON_TRIP
        driverClient.startTrip(driverId, token);

        ride.setStatus(RideStatus.IN_PROGRESS);
        rideRepository.save(ride);
        lifecycleEvents.ride(Type.RIDE_STARTED, ride);
        lifecycleEvents.ride(Type.FARE_UPDATED, ride);


    }

    @Override
    @Transactional
    public void completeRide(UUID rideId, UUID driverId, String token) {

        Ride ride = rideRepository.findByIdForUpdate(rideId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Ride not found"
                ));

        if (!driverId.equals(ride.getDriverId())) {
            throw new InvalidRideStatusException(
                    "You are not authorized to complete this ride"
            );
        }

        if (ride.getStatus() != RideStatus.IN_PROGRESS) {
            throw new InvalidRideStatusException(
                    "Only rides in progress can be completed"
            );
        }

        List<RideBooking> bookings =
                rideBookingRepository.findByRideId(rideId);

        if (bookings.isEmpty()) {
            throw new InvalidRideStatusException(
                    "Ride cannot be completed without bookings"
            );
        }

        for (RideBooking booking : bookings) {

            // Terminal unsuccessful bookings have no active passenger journey.
            if (booking.getStatus() == BookingStatus.CANCELLED
                    || booking.getStatus() == BookingStatus.REJECTED) {
                continue;
            }

            if (booking.getStatus() != BookingStatus.COMPLETED) {
                throw new InvalidRideStatusException(
                        "All active passenger journeys must be completed"
                );
            }

            List<RideStop> stops =
                    rideStopRepository.findByBookingId(booking.getId());

            if (stops.size() != 2) {
                throw new InvalidRideStatusException(
                        "Every active booking must have exactly two stops"
                );
            }

            boolean pickupCompleted = false;
            boolean dropCompleted = false;

            for (RideStop stop : stops) {

                if (stop.getStatus() != StopStatus.COMPLETED) {
                    throw new InvalidRideStatusException(
                            "All passenger stops must be completed"
                    );
                }

                if (stop.getStopType() == StopType.PICKUP) {
                    if (pickupCompleted) {
                        throw new InvalidRideStatusException(
                                "Duplicate pickup stop found"
                        );
                    }
                    pickupCompleted = true;

                } else if (stop.getStopType() == StopType.DROP) {
                    if (dropCompleted) {
                        throw new InvalidRideStatusException(
                                "Duplicate drop stop found"
                        );
                    }
                    dropCompleted = true;
                }
            }

            if (!pickupCompleted || !dropCompleted) {
                throw new InvalidRideStatusException(
                        "Every active booking must have a completed pickup and drop"
                );
            }
        }

        // Update Driver Service: ON_TRIP -> AVAILABLE
        driverClient.completeTrip(driverId, token);

        // Update Ride: IN_PROGRESS -> COMPLETED
        ride.setStatus(RideStatus.COMPLETED);
        rideRepository.save(ride);
        lifecycleEvents.ride(Type.RIDE_COMPLETED, ride);
    }

    
    private void validateRideStops(UUID rideId) {
        List<RideStop> stops =
                rideStopRepository.findByRideIdOrderBySequenceAsc(rideId);

        if (stops.isEmpty()) {
            throw new InvalidRideStatusException(
                    "RIde cannot be started without pickup and drop stops"
            );
        }

        List<RideBooking> bookings = rideBookingRepository.findByRideId(rideId);

        if (bookings.isEmpty()) {
            throw new InvalidRideStatusException(
                    "Ride cannot be started without confirmed booking"
            );
        }

        Set<UUID> cancelledIds = new HashSet<>();
        for (RideBooking booking : bookings) {
            if (booking.getStatus() == BookingStatus.CANCELLED) cancelledIds.add(booking.getId());
        }
        if (bookings.stream().allMatch(b -> b.getStatus() == BookingStatus.CANCELLED)) {
            throw new InvalidRideStatusException("Ride requires an active booking");
        }

        Map<UUID, Integer> pickupPositions = new HashMap<>();
        Map<UUID, Integer> dropPositions = new HashMap<>();

        for (int i = 0; i < stops.size(); i++) {

            RideStop stop = stops.get(i);
            if (cancelledIds.contains(stop.getBookingId())) continue;

            if (stop.getStatus() != StopStatus.PENDING) {
                throw new InvalidRideStatusException(
                        "All stops must be pending before ride starts"
                );
            }

            if (stop.getStopType() == StopType.PICKUP) {
                if (pickupPositions.put(stop.getBookingId(), i) != null) {
                    throw new InvalidRideStatusException(
                            "Duplicate pickup stop found"
                    );
                }
            } else if (stop.getStopType() == StopType.DROP) {
                if (dropPositions.put(stop.getBookingId(), i) != null) {
                    throw new InvalidRideStatusException(
                            "Duplicate drop stop found"
                    );
                }
            }
        }

        for (RideBooking booking : bookings) {

            if (booking.getStatus() == BookingStatus.CANCELLED) continue;
            if (booking.getStatus() != BookingStatus.CONFIRMED) {
                throw new InvalidRideStatusException(
                        "All bookings must be confirmed before the ride starts"
                );
            }

            UUID bookingId = booking.getId();

            Integer pickupPosition = pickupPositions.get(bookingId);
            Integer dropPosition = dropPositions.get(bookingId);

            if (pickupPosition == null || dropPosition == null) {
                throw new InvalidRideStatusException(
                        "Every booking must have one pickup and one drop stop"
                );
            }

            if (pickupPosition >= dropPosition) {
                throw new InvalidRideStatusException(
                        "Pickup must appear before drop"
                );
            }
        }
    }
}