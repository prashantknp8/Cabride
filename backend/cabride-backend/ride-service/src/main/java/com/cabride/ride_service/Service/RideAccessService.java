package com.cabride.ride_service.Service;

import com.cabride.ride_service.Client.DriverClient;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Exception.*;
import com.cabride.ride_service.Repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
@RequiredArgsConstructor
public class RideAccessService {
    private final RideRepository rides;
    private final RideBookingRepository bookings;
    private final DriverClient drivers;
    private final PassengerConsentRepository consents;
    private final RouteChangeProposalRepository proposals;
    public static final List<RideStatus> ACTIVE = List.of(RideStatus.ACCEPTED, RideStatus.IN_PROGRESS);
    public static final List<BookingStatus> MEMBERS = List.of(BookingStatus.CONFIRMED, BookingStatus.COMPLETED);

    public UUID driverId(Authentication auth, String authorization) {
        if (!isDriver(auth)) throw denied();
        if (authorization == null || !authorization.startsWith("Bearer ")) throw denied();
        var driver = drivers.getMyDriverProfile(authorization.substring(7));
        if (driver == null || !UUID.fromString(auth.getName()).equals(driver.getUserId())) throw denied();
        return driver.getId();
    }
    public boolean isDriver(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_DRIVER"));
    }
    public Ride ride(UUID id) {
        return rides.findById(id).orElseThrow(() -> new ResourceNotFoundException("Ride not found"));
    }
    public Ride requireMember(UUID id, Authentication auth, String token) {
        Ride ride = ride(id);
        boolean allowed = isDriver(auth) ? ride.getDriverId().equals(driverId(auth, token)) :
                bookings.existsByRideIdAndPassengerIdAndStatusIn(id, UUID.fromString(auth.getName()), MEMBERS);
        if (!allowed) throw denied();
        return ride;
    }
    public RouteChangeProposal requireProposal(UUID id, Authentication auth, String token) {
        var proposal = proposals.findById(id).orElseThrow(() -> new ResourceNotFoundException("Proposal not found"));
        UUID user = UUID.fromString(auth.getName());
        boolean allowed = isDriver(auth) ? ride(proposal.getRideId()).getDriverId().equals(driverId(auth, token)) :
                consents.existsByProposalIdAndPassengerId(id, user) || bookings.findById(proposal.getRequestingBookingId())
                        .map(b -> user.equals(b.getPassengerId())).orElse(false);
        if (!allowed) throw denied();
        return proposal;
    }
    public static UnauthorizedRideAccessException denied() { return new UnauthorizedRideAccessException("Access denied"); }
}
