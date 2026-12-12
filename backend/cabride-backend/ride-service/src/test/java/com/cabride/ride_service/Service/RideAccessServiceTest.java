package com.cabride.ride_service.Service;
import com.cabride.ride_service.Client.DriverClient;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Exception.UnauthorizedRideAccessException;
import com.cabride.ride_service.Repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RideAccessServiceTest {
    private final RideRepository rides=mock(RideRepository.class);
    private final RideBookingRepository bookings=mock(RideBookingRepository.class);
    private final PassengerConsentRepository consents=mock(PassengerConsentRepository.class);
    private final RouteChangeProposalRepository proposals=mock(RouteChangeProposalRepository.class);
    private final RideAccessService access=new RideAccessService(rides,bookings,mock(DriverClient.class),consents,proposals);
    private final UUID user=UUID.randomUUID(), rideId=UUID.randomUUID();
    private final UsernamePasswordAuthenticationToken auth=new UsernamePasswordAuthenticationToken(user.toString(),null,List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
    @Test void deniesUnrelatedPassenger() {
        when(rides.findById(rideId)).thenReturn(Optional.of(Ride.builder().id(rideId).build()));
        assertThrows(UnauthorizedRideAccessException.class,()->access.requireMember(rideId,auth,null));
    }
    @Test void permitsConfirmedMember() {
        Ride ride=Ride.builder().id(rideId).build();
        when(rides.findById(rideId)).thenReturn(Optional.of(ride));
        when(bookings.existsByRideIdAndPassengerIdAndStatusIn(rideId,user,RideAccessService.MEMBERS)).thenReturn(true);
        assertSame(ride,access.requireMember(rideId,auth,null));
    }
    @Test void deniesPassengerDriverOperation() {
        assertThrows(UnauthorizedRideAccessException.class,()->access.driverId(auth,"Bearer token"));
    }
    @Test void deniesUnrelatedProposal() {
        UUID id=UUID.randomUUID(); RouteChangeProposal proposal=new RouteChangeProposal();
        proposal.setId(id); proposal.setRideId(rideId); proposal.setRequestingBookingId(UUID.randomUUID());
        when(proposals.findById(id)).thenReturn(Optional.of(proposal));
        assertThrows(UnauthorizedRideAccessException.class,()->access.requireProposal(id,auth,null));
    }
}
