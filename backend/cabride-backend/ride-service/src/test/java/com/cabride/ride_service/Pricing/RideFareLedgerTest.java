package com.cabride.ride_service.Pricing;

import com.cabride.ride_service.Client.RoutingProvider;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RideFareLedgerTest {
    private final RideFareSegmentRepository segments = mock(RideFareSegmentRepository.class);
    private final RideStopRepository stops = mock(RideStopRepository.class);
    private final RideFareLedger ledger = new RideFareLedger(segments, stops, mock(RideBookingRepository.class), mock(RoutingProvider.class), mock(RidePricingService.class));
    private final Ride ride = Ride.builder().id(UUID.randomUUID()).routeVersion(2L).status(RideStatus.IN_PROGRESS).build();
    private final RideStop destination = RideStop.builder().id(UUID.randomUUID()).build();
    private final UUID booking = UUID.randomUUID();
    private RideFareSegment row;

    @BeforeEach void setup() {
        row = new RideFareSegment();
        row.setRideId(ride.getId()); row.setToStopId(destination.getId());
        row.setFromStopId(UUID.randomUUID()); row.setRouteVersion(2L);
        row.getAllocations().put(booking.toString(), new BigDecimal("37.50"));
    }
    private void incoming() {
        when(segments.findByRideIdAndToStopId(ride.getId(), destination.getId())).thenReturn(Optional.of(row));
    }
    @Test void settlesOnlyOnce() {
        incoming();
        when(stops.findById(row.getFromStopId())).thenReturn(Optional.of(RideStop.builder().status(StopStatus.COMPLETED).build()));
        ledger.settle(ride,destination);
        LocalDateTime settled = row.getSettledAt();
        assertNotNull(settled);
        ledger.settle(ride,destination);
        assertEquals(settled,row.getSettledAt());
        verify(segments,times(1)).save(row);
    }
    @Test void rejectsStaleUnsettledSegment() {
        incoming(); row.setRouteVersion(1L);
        assertThrows(IllegalStateException.class,()->ledger.settle(ride,destination));
        assertNull(row.getSettledAt()); verify(segments,never()).save(any());
    }
    @Test void preservesSettledHistoricalSegment() {
        incoming(); row.setRouteVersion(1L); row.setSettledAt(LocalDateTime.now().minusHours(1));
        var timestamp = row.getSettledAt();
        ledger.settle(ride,destination);
        assertEquals(timestamp,row.getSettledAt());
        assertEquals(new BigDecimal("37.50"),row.getAllocations().get(booking.toString()));
        verify(segments,never()).save(any());
    }
    @Test void rejectsIncompleteOrigin() {
        incoming();
        when(stops.findById(row.getFromStopId())).thenReturn(Optional.of(RideStop.builder().status(StopStatus.PENDING).build()));
        assertThrows(IllegalStateException.class,()->ledger.settle(ride,destination));
        assertNull(row.getSettledAt());
    }
    @Test void finalFareIncludesHistoricalAllocationsOnlyForPassenger() {
        row.setSettledAt(LocalDateTime.now()); row.setRouteVersion(1L);
        RideFareSegment other = new RideFareSegment(); other.setSettledAt(LocalDateTime.now());
        other.getAllocations().put(booking.toString(),new BigDecimal("60.00"));
        other.getAllocations().put(UUID.randomUUID().toString(),new BigDecimal("30.00"));
        when(segments.findByRideId(ride.getId())).thenReturn(List.of(row,other));
        assertEquals(new BigDecimal("97.50"),ledger.finalizedFare(ride.getId(),booking));
    }
    @Test void rejectsUnsettledPassengerFare() {
        when(segments.findByRideId(ride.getId())).thenReturn(List.of(row));
        assertThrows(IllegalStateException.class,()->ledger.finalizedFare(ride.getId(),booking));
    }
}
