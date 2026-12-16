
package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Dto.Response.RouteInsertionCandidate;
import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.StopStatus;
import com.cabride.ride_service.Enums.StopType;
import com.cabride.ride_service.Dto.Response.RouteInsertionResult;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideStopRepository;
import com.cabride.ride_service.Service.RouteCalculationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class RouteInsertionServiceImplTest {



    @Mock
    private RideRepository rideRepository;

    @Mock
    private RideStopRepository rideStopRepository;

    @Mock
    private RouteCalculationService routeCalculationService;

    @InjectMocks
    private RouteInsertionServiceImpl routeInsertionService;





    @Test
    void onboardDropRequiresCompletedPickupEvidence() {
        UUID booking = UUID.randomUUID();
        RideStop drop = createStop(booking, StopType.DROP);
        assertTrue(RouteOrderValidator.isPickupBeforeDrop(List.of(drop), java.util.Set.of(booking)));
        assertFalse(RouteOrderValidator.isPickupBeforeDrop(List.of(drop)));
        assertFalse(RouteOrderValidator.isPickupBeforeDrop(List.of(drop, drop), java.util.Set.of(booking)));
        assertFalse(RouteOrderValidator.isPickupBeforeDrop(List.of(createStop(booking, StopType.PICKUP), drop), java.util.Set.of(booking)));
    }

    @Test
    void validateStopOrder_shouldReturnFeasibleForValidSequence() {
        UUID bookingId = UUID.randomUUID();

        List<RideStop> stops = List.of(
                createStop(bookingId, StopType.PICKUP),
                createStop(bookingId, StopType.DROP)
        );

        RouteInsertionResult result =
                routeInsertionService.validateStopOrder(stops);

        assertTrue(result.isFeasible());
        assertEquals("Stop order is valid", result.getReason());
    }

    @Test
    void validateStopOrder_shouldRejectInvalidPickupDropSequence() {
        UUID bookingId = UUID.randomUUID();

        List<RideStop> stops = List.of(
                createStop(bookingId, StopType.DROP),
                createStop(bookingId, StopType.PICKUP)
        );

        RouteInsertionResult result =
                routeInsertionService.validateStopOrder(stops);

        assertFalse(result.isFeasible());
        assertEquals(
                "Invalid route: pickup must precede drop-off for every booking",
                result.getReason()
        );
    }

    @Test
    void validateStopOrder_shouldRejectEmptyStopList() {

        RouteInsertionResult result =
                routeInsertionService.validateStopOrder(List.of());

        assertFalse(result.isFeasible());
    }

    @Test
    void generateCandidates_shouldGenerateValidInsertionCandidates() {
        UUID existingBookingId = UUID.randomUUID();
        UUID newBookingId = UUID.randomUUID();

        List<RideStop> existingStops = List.of(
                createStop(existingBookingId, StopType.PICKUP),
                createStop(existingBookingId, StopType.DROP)
        );

        RideStop newPickup = createStop(newBookingId, StopType.PICKUP);
        RideStop newDrop = createStop(newBookingId, StopType.DROP);

        List<RouteInsertionCandidate> candidates =
                routeInsertionService.generateCandidates(
                        existingStops, newPickup, newDrop
                );

        assertFalse(candidates.isEmpty());
    }

    @Test
    void generateCandidates_shouldRejectDifferentBookingIds() {
        RideStop newPickup = createStop(UUID.randomUUID(), StopType.PICKUP);
        RideStop newDrop = createStop(UUID.randomUUID(), StopType.DROP);

        assertThrows(
                IllegalArgumentException.class,
                () -> routeInsertionService.generateCandidates(
                        List.of(), newPickup, newDrop
                )
        );
    }

    @Test
    void generateCandidates_shouldRejectNullPickup() {
        RideStop newDrop = createStop(UUID.randomUUID(), StopType.DROP);

        assertThrows(
                IllegalArgumentException.class,
                () -> routeInsertionService.generateCandidates(
                        List.of(), null, newDrop
                )
        );
    }

    @Test
    void generateCandidates_shouldRejectNullDrop() {
        RideStop newPickup = createStop(UUID.randomUUID(), StopType.PICKUP);

        assertThrows(
                IllegalArgumentException.class,
                () -> routeInsertionService.generateCandidates(
                        List.of(), newPickup, null
                )
        );
    }

    @Test
    void generateCandidates_shouldRejectInvalidExistingBookingOrder() {
        UUID existingBookingId = UUID.randomUUID();
        UUID newBookingId = UUID.randomUUID();

        List<RideStop> existingStops = List.of(
                createStop(existingBookingId, StopType.DROP),
                createStop(existingBookingId, StopType.PICKUP)
        );

        RideStop newPickup = createStop(newBookingId, StopType.PICKUP);
        RideStop newDrop = createStop(newBookingId, StopType.DROP);

        List<RouteInsertionCandidate> candidates =
                routeInsertionService.generateCandidates(
                        existingStops, newPickup, newDrop
                );

        assertTrue(candidates.isEmpty());
    }



    @Test
    void generateCandidates_shouldInsertNewStopsAfterLastFixedStop() {
        UUID existingBookingId = UUID.randomUUID();
        UUID newBookingId = UUID.randomUUID();

        // Create existing stops and mark them as fixed.
        RideStop existingPickup = createStop(
                existingBookingId, StopType.PICKUP
        );
        existingPickup.setStatus(StopStatus.COMPLETED);

        RideStop existingDrop = createStop(
                existingBookingId, StopType.DROP
        );
        existingDrop.setStatus(StopStatus.ARRIVED);

        List<RideStop> existingStops = List.of(
                existingPickup, existingDrop
        );

        // Create the new passenger's pending stops.
        RideStop newPickup = createStop(
                newBookingId, StopType.PICKUP
        );
        RideStop newDrop = createStop(
                newBookingId, StopType.DROP
        );

        List<RouteInsertionCandidate> candidates =
                routeInsertionService.generateCandidates(
                        existingStops, newPickup, newDrop
                );

        assertFalse(candidates.isEmpty());

        for (RouteInsertionCandidate candidate : candidates) {
            assertTrue(candidate.getPickupIndex() > 1);
            assertTrue(candidate.getDropIndex() > 1);
        }
    }


    @Test
    void generateCandidates_shouldInsertNewStopsAfterAllFixedStops() {
        UUID existingBookingId = UUID.randomUUID();
        UUID newBookingId = UUID.randomUUID();

        RideStop existingPickup = createStop(
                existingBookingId, StopType.PICKUP
        );
        existingPickup.setStatus(StopStatus.COMPLETED);

        RideStop existingDrop = createStop(
                existingBookingId, StopType.DROP
        );
        existingDrop.setStatus(StopStatus.SKIPPED);

        List<RideStop> existingStops = List.of(
                existingPickup, existingDrop
        );

        RideStop newPickup = createStop(
                newBookingId, StopType.PICKUP
        );
        RideStop newDrop = createStop(
                newBookingId, StopType.DROP
        );

        List<RouteInsertionCandidate> candidates =
                routeInsertionService.generateCandidates(
                        existingStops, newPickup, newDrop
                );

        assertFalse(candidates.isEmpty());

        for (RouteInsertionCandidate candidate : candidates) {
            assertTrue(candidate.getPickupIndex() > 1);
            assertTrue(candidate.getDropIndex() > 1);
        }
    }



    @Test
    void poolingDiagnosticsPreserveThresholds() {
        org.springframework.test.util.ReflectionTestUtils.setField(routeInsertionService, "maxPickupWaitSeconds", 300.0);
        org.springframework.test.util.ReflectionTestUtils.setField(routeInsertionService, "maxPassengerDelaySeconds", 300.0);
        org.springframework.test.util.ReflectionTestUtils.setField(routeInsertionService, "maxRouteDetourPercentage", 0.15);
        assertNull(routeInsertionService.poolingRejection(150, 1000, 300, List.of()));
        assertEquals("pickup_wait", routeInsertionService.poolingRejection(0, 1000, 301, List.of()));
        assertEquals("route_detour", routeInsertionService.poolingRejection(151, 1000, 0, List.of()));
        assertEquals("invalid_metrics", routeInsertionService.poolingRejection(Double.NaN, 1000, 0, List.of()));
        var impact = new com.cabride.ride_service.Dto.Response.PassengerDetourResult(UUID.randomUUID(), 0, 0, 0, 0, 301, 301, 301);
        assertEquals("passenger_delay", routeInsertionService.poolingRejection(0, 1000, 0, List.of(impact)));
    }

    private RideStop createStop(UUID bookingId, StopType stopType) {
        RideStop stop = new RideStop();
        stop.setBookingId(bookingId);
        stop.setStopType(stopType);
        stop.setStatus(StopStatus.PENDING);
        return stop;
    }

}
