package com.cabride.ride_service.Pricing;
import com.cabride.ride_service.Client.RoutingProvider;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Exception.UnauthorizedRideAccessException;
import com.cabride.ride_service.Repository.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class PassengerFareServiceTest {
    @Test void deniesAnotherPassengersFare() {
        var bookings=mock(RideBookingRepository.class);
        var segments=mock(RideFareSegmentRepository.class);
        var service=new PassengerFareService(bookings,mock(RideStopRepository.class),segments,mock(RouteChangeProposalStopRepository.class),mock(RoutingProvider.class),mock(RidePricingService.class));
        UUID rideId=UUID.randomUUID(), bookingId=UUID.randomUUID();
        var ride=Ride.builder().id(rideId).status(RideStatus.IN_PROGRESS).build();
        when(bookings.findById(bookingId)).thenReturn(Optional.of(RideBooking.builder().id(bookingId).rideId(rideId).passengerId(UUID.randomUUID()).status(BookingStatus.CONFIRMED).build()));
        assertThrows(UnauthorizedRideAccessException.class,()->service.fare(ride,bookingId,UUID.randomUUID()));
        verifyNoInteractions(segments);
    }
}
