package com.cabride.ride_service.Service;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Security.WebSocketPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import java.time.Instant;
import java.util.*;
@Service @RequiredArgsConstructor
public class LiveTrackingAccessService {
    private final RideRepository rides;
    private final RideBookingRepository bookings;
    private final RideAccessService rideAccess;
    public void requireReader(UUID rideId, org.springframework.security.core.Authentication auth, String token) {
        Ride ride = rideAccess.ride(rideId);
        if (!RideAccessService.ACTIVE.contains(ride.getStatus())) throw RideAccessService.denied();
        boolean allowed = rideAccess.isDriver(auth)
            ? Objects.equals(ride.getDriverId(), rideAccess.driverId(auth, token))
            : auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CUSTOMER"))
              && bookings.existsByRideIdAndPassengerIdAndStatusIn(rideId, UUID.fromString(auth.getName()), List.of(BookingStatus.CONFIRMED));
        if (!allowed) throw RideAccessService.denied();
    }
    public Set<UUID> recipients(UUID rideId, WebSocketPrincipal driver) {
        Ride ride = rides.findById(rideId).orElseThrow(() -> new AccessDeniedException("Location denied"));
        if (driver.driverId() == null || !"DRIVER".equals(driver.role()) || !driver.expiresAt().isAfter(Instant.now()) || !driver.driverId().equals(ride.getDriverId()) || !RideAccessService.ACTIVE.contains(ride.getStatus())) throw new AccessDeniedException("Location denied");
        Set<UUID> users = new HashSet<>();
        users.add(driver.userId());
        for (RideBooking booking : bookings.findByRideId(rideId)) if (booking.getStatus() == BookingStatus.CONFIRMED) users.add(booking.getPassengerId());
        return users;
    }
}
