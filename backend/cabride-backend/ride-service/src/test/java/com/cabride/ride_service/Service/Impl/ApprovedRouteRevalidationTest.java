package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Client.*;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Service.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApprovedRouteRevalidationTest {
    final RideRepository rides = mock(RideRepository.class);
    final RouteCalculationService routing = mock(RouteCalculationService.class);
    final LiveRouteContextService live = mock(LiveRouteContextService.class);
    final RouteInsertionServiceImpl service = new RouteInsertionServiceImpl(rides,
            mock(RideStopRepository.class), routing, live);
    final UUID rideId = UUID.randomUUID(), existing = UUID.randomUUID(), newcomer = UUID.randomUUID();
    final RideStop pickup = RideStop.builder().id(UUID.randomUUID()).bookingId(existing)
            .stopType(StopType.PICKUP).status(StopStatus.COMPLETED).sequence(1).latitude(26.0).longitude(80.0).build();
    final RideStop drop = RideStop.builder().id(UUID.randomUUID()).bookingId(existing)
            .stopType(StopType.DROP).status(StopStatus.PENDING).sequence(2).latitude(26.1).longitude(80.1).build();
    ApprovedRouteRevalidationTest() {
        Ride ride = new Ride(); ride.setStatus(RideStatus.IN_PROGRESS); ride.setRideType(RideType.SHARED); ride.setAvailableSeats(1);
        when(rides.findById(rideId)).thenReturn(Optional.of(ride));
        ReflectionTestUtils.setField(service,"maxPassengerDelaySeconds",300.0);
        ReflectionTestUtils.setField(service,"maxPickupWaitSeconds",300.0);
        ReflectionTestUtils.setField(service,"maxRouteDetourPercentage",0.15);
    }
    RouteChangeProposalStop snapshot(RideStop s, int seq) {
        return RouteChangeProposalStop.builder().sourceStopId(s.getId()).bookingId(s.getBookingId())
                .stopType(s.getStopType()).status(s.getStatus()).sequence(seq).latitude(s.getLatitude()).longitude(s.getLongitude()).build();
    }
    List<RouteChangeProposalStop> approved() {
        return List.of(snapshot(pickup,1), snapshot(drop,2),
                RouteChangeProposalStop.builder().bookingId(newcomer).stopType(StopType.PICKUP).status(StopStatus.PENDING).sequence(3).latitude(26.11).longitude(80.11).build(),
                RouteChangeProposalStop.builder().bookingId(newcomer).stopType(StopType.DROP).status(StopStatus.PENDING).sequence(4).latitude(26.12).longitude(80.12).build());
    }
    void context() { when(live.load(rideId)).thenReturn(Optional.of(new LiveRouteContextService.Context(new Coordinate(80.05,26.05),System.currentTimeMillis(),List.of(drop),List.of(pickup)))); }
    @Test void missingGpsRejectsWithoutRouting() {
        when(live.load(rideId)).thenReturn(Optional.empty());
        assertFalse(service.revalidateApprovedRoute(rideId,newcomer,approved()).isFeasible()); verifyNoInteractions(routing);
    }
    @Test void exactRouteRevalidatedFromLiveOrigin() {
        context();
        when(routing.calculateRoute(anyList())).thenReturn(new RouteResult(1000,100,"",List.of(new RouteLegResult(1000,100))),
                new RouteResult(1100,120,"",List.of(new RouteLegResult(1000,100),new RouteLegResult(50,10),new RouteLegResult(50,10))));
        var result = service.revalidateApprovedRoute(rideId,newcomer,approved());
        assertTrue(result.isFeasible()); assertEquals(110.0,result.getPickupWaitSeconds());
        assertEquals(0.0,result.getPassengerImpacts().get(0).getMaximumDelaySeconds());
        verify(routing,times(2)).calculateRoute(anyList());
    }
    @Test void staleFinishedStopRejectsWithoutRouting() {
        context(); var stops = approved(); stops.get(0).setLatitude(27.0);
        assertFalse(service.revalidateApprovedRoute(rideId,newcomer,stops).isFeasible()); verifyNoInteractions(routing);
    }
    @Test void excessivePickupWaitRejectsExactRoute() {
        context(); when(routing.calculateRoute(anyList())).thenReturn(new RouteResult(1000,100,"",List.of(new RouteLegResult(1000,100))),
                new RouteResult(1100,420,"",List.of(new RouteLegResult(1000,100),new RouteLegResult(50,310),new RouteLegResult(50,10))));
        assertFalse(service.revalidateApprovedRoute(rideId,newcomer,approved()).isFeasible());
    }
}
