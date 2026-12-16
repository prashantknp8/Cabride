package com.cabride.ride_service.Service;

import com.cabride.ride_service.Dto.Response.DriverLocationResponse;
import com.cabride.ride_service.Entity.Ride;
import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.RideStatus;
import com.cabride.ride_service.Enums.StopStatus;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideStopRepository;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LiveRouteContextServiceTest {
    private final UUID id = UUID.randomUUID();
    private final RideRepository rides = mock(RideRepository.class);
    private final RideStopRepository stops = mock(RideStopRepository.class);
    private final DriverLocationCache cache = mock(DriverLocationCache.class);
    private final LiveRouteContextService service = new LiveRouteContextService(rides, stops, cache);
    private void ride(RideStatus status) {
        Ride ride = new Ride(); ride.setStatus(status);
        when(rides.findById(id)).thenReturn(Optional.of(ride));
    }
    private void gps(long timestamp) {
        when(cache.latest(id)).thenReturn(Optional.of(new DriverLocationResponse(id, 26.5, 80.2, null, null, null, timestamp)));
    }
    private RideStop stop(StopStatus status) {
        RideStop stop = new RideStop(); stop.setStatus(status); stop.setLatitude(26.6); stop.setLongitude(80.3); return stop;
    }
    @Test void startsAtGpsAndExcludesFinishedStops() {
        ride(RideStatus.IN_PROGRESS); gps(System.currentTimeMillis());
        RideStop arrived = stop(StopStatus.ARRIVED), pending = stop(StopStatus.PENDING);
        when(stops.findByRideIdOrderBySequenceAsc(id)).thenReturn(List.of(stop(StopStatus.COMPLETED), stop(StopStatus.SKIPPED), arrived, pending));
        var context = service.load(id).orElseThrow();
        assertEquals(List.of(arrived, pending), context.remainingStops());
        assertEquals(3, context.coordinates().size());
        assertEquals(80.2, context.coordinates().get(0).getLongitude(), 0.00001);
        assertEquals(26.5, context.coordinates().get(0).getLatitude(), 0.00001);
    }
    @Test void rejectsStaleGps() {
        ride(RideStatus.IN_PROGRESS); gps(System.currentTimeMillis() - 61000);
        assertTrue(service.load(id).isEmpty()); verifyNoInteractions(stops);
    }
    @Test void rejectsMissingGps() {
        ride(RideStatus.IN_PROGRESS); when(cache.latest(id)).thenReturn(Optional.empty());
        assertTrue(service.load(id).isEmpty()); verifyNoInteractions(stops);
    }
    @Test void rejectsPreDepartureRide() {
        ride(RideStatus.ACCEPTED); assertTrue(service.load(id).isEmpty()); verifyNoInteractions(cache, stops);
    }
    @Test void rejectsEmptyRemainingRoute() {
        ride(RideStatus.IN_PROGRESS); gps(System.currentTimeMillis());
        when(stops.findByRideIdOrderBySequenceAsc(id)).thenReturn(List.of(stop(StopStatus.COMPLETED)));
        assertTrue(service.load(id).isEmpty());
    }
}
