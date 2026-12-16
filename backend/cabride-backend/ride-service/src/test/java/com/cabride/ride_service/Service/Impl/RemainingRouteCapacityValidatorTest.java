package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.StopType;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class RemainingRouteCapacityValidatorTest {
    private final UUID onboard = UUID.randomUUID();
    private final UUID incoming = UUID.randomUUID();
    private RideStop stop(UUID id, StopType type) {
        return RideStop.builder().bookingId(id).stopType(type).build();
    }
    @Test void rejectsPickupBeforeSeatReleased() {
        assertFalse(RemainingRouteCapacityValidator.isFeasible(List.of(
                stop(incoming, StopType.PICKUP), stop(onboard, StopType.DROP),
                stop(incoming, StopType.DROP)), Set.of(onboard), 1));
    }
    @Test void permitsPickupAfterSeatReleased() {
        assertTrue(RemainingRouteCapacityValidator.isFeasible(List.of(
                stop(onboard, StopType.DROP), stop(incoming, StopType.PICKUP),
                stop(incoming, StopType.DROP)), Set.of(onboard), 1));
    }
    @Test void permitsOverlapWhenCapacityAllows() {
        assertTrue(RemainingRouteCapacityValidator.isFeasible(List.of(
                stop(incoming, StopType.PICKUP), stop(onboard, StopType.DROP),
                stop(incoming, StopType.DROP)), Set.of(onboard), 2));
    }
    @Test void rejectsInvalidInitialOccupancyAndUnmatchedDrop() {
        assertFalse(RemainingRouteCapacityValidator.isFeasible(List.of(
                stop(onboard, StopType.DROP)), Set.of(onboard), 0));
        assertFalse(RemainingRouteCapacityValidator.isFeasible(List.of(
                stop(onboard, StopType.DROP)), Set.of(), 2));
    }
    @Test void separatesPhysicalOccupancyFromFutureReservations() {
        var snapshot = RemainingRouteCapacityValidator.calculate(List.of(
                stop(onboard, StopType.DROP), stop(incoming, StopType.PICKUP),
                stop(incoming, StopType.DROP)), Set.of(onboard), 1).orElseThrow();
        assertEquals(1, snapshot.physicalOccupancy());
        assertEquals(1, snapshot.futureReservations());
        assertEquals(0, snapshot.physicallyAvailable());
        assertEquals(1, snapshot.peakOccupancy());
        assertEquals(0, snapshot.minimumAvailable());
    }
    @Test void sequentialFutureReservationsMayExceedPhysicalCapacity() {
        UUID later = UUID.randomUUID();
        var snapshot = RemainingRouteCapacityValidator.calculate(List.of(
                stop(incoming, StopType.PICKUP), stop(incoming, StopType.DROP),
                stop(later, StopType.PICKUP), stop(later, StopType.DROP)), Set.of(), 1).orElseThrow();
        assertEquals(2, snapshot.futureReservations());
        assertEquals(1, snapshot.physicallyAvailable());
        assertEquals(1, snapshot.peakOccupancy());
    }
    @Test void invalidRouteDoesNotReturnNegativeAvailability() {
        assertTrue(RemainingRouteCapacityValidator.calculate(List.of(
                stop(incoming, StopType.PICKUP), stop(onboard, StopType.DROP),
                stop(incoming, StopType.DROP)), Set.of(onboard), 1).isEmpty());
    }
    @Test void deferredReservationsDoNotInflatePhysicalCapacity() {
        var stops = List.of(stop(onboard, StopType.DROP), stop(incoming, StopType.PICKUP),
                stop(incoming, StopType.DROP));
        long capacity = RemainingRouteCapacityValidator.capacityFromReservations(0, stops, Set.of(incoming));
        assertEquals(1, capacity);
        assertTrue(RemainingRouteCapacityValidator.isFeasible(stops, Set.of(onboard), capacity));
    }
    @Test void invalidInventoryFailsClosed() {
        var drop = stop(onboard, StopType.DROP);
        assertEquals(-1, RemainingRouteCapacityValidator.legacyCapacity(0, List.of(drop, drop)));
        assertEquals(-1, RemainingRouteCapacityValidator.capacityFromReservations(0, List.of(drop), Set.of(incoming)));
        assertEquals(-1, RemainingRouteCapacityValidator.legacyCapacity(Long.MAX_VALUE, List.of(drop)));
    }
    @Test void onlyLegacyReservationsReturnInventory() {
        assertTrue(RemainingRouteCapacityValidator.consumesLegacySeat(null));
        assertTrue(RemainingRouteCapacityValidator.consumesLegacySeat(false));
        assertFalse(RemainingRouteCapacityValidator.consumesLegacySeat(true));
    }
}
