package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;

class FinishedStopPreservationTest {
    private final RideStop stop = RideStop.builder().id(UUID.randomUUID())
            .bookingId(UUID.randomUUID()).stopType(StopType.PICKUP)
            .status(StopStatus.COMPLETED).sequence(1).latitude(26.0).longitude(80.0)
            .completedAt(LocalDateTime.now()).build();
    private RouteChangeProposalStop snapshot() {
        return RouteChangeProposalStop.builder().sourceStopId(stop.getId())
                .bookingId(stop.getBookingId()).stopType(stop.getStopType())
                .status(stop.getStatus()).sequence(stop.getSequence())
                .latitude(stop.getLatitude()).longitude(stop.getLongitude()).build();
    }
    @Test void unchangedHistoryIsAccepted() {
        var completedAt = stop.getCompletedAt();
        assertDoesNotThrow(() -> RouteChangeProposalServiceImpl.validateFinishedStops(List.of(stop), List.of(snapshot())));
        assertEquals(completedAt, stop.getCompletedAt());
    }
    @Test void removedHistoryIsRejected() {
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateFinishedStops(List.of(stop), List.of()));
    }
    @Test void reorderedHistoryIsRejected() {
        var proposed = snapshot(); proposed.setSequence(2);
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateFinishedStops(List.of(stop), List.of(proposed)));
    }
    @Test void stalePendingSnapshotIsRejected() {
        var proposed = snapshot(); proposed.setStatus(StopStatus.PENDING);
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateFinishedStops(List.of(stop), List.of(proposed)));
    }
    @Test void fabricatedHistoryIsRejected() {
        var proposed = snapshot(); proposed.setSourceStopId(null);
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateFinishedStops(List.of(), List.of(proposed)));
    }
    @Test void skippedHistoryIsAlsoProtected() {
        stop.setStatus(StopStatus.SKIPPED); var proposed = snapshot(); proposed.setLatitude(27.0);
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateFinishedStops(List.of(stop), List.of(proposed)));
    }
}
