package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.StopType;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Read-only occupancy simulation for the remaining route. */
final class RemainingRouteCapacityValidator {
    private RemainingRouteCapacityValidator() {}

    record SeatSnapshot(long capacity, long physicalOccupancy, long futureReservations,
                        long physicallyAvailable, long peakOccupancy, long minimumAvailable) {}

    static boolean isFeasible(List<RideStop> stops, Set<UUID> onboard, long capacity) {
        return calculate(stops, onboard, capacity).isPresent();
    }

    /** Inventory for the active route only, before any deferred reservation is activated. */
    static long legacyCapacity(long unreservedSeats, List<RideStop> activeStops) {
        return capacityFromReservations(unreservedSeats, activeStops, Set.of());
    }

    /** Deferred bookings do not consume legacy inventory, even after activation. */
    static long capacityFromReservations(long unreservedSeats, List<RideStop> activeStops,
                                         Set<UUID> deferredBookings) {
        if (unreservedSeats < 0 || activeStops == null || deferredBookings == null) return -1;
        Set<UUID> drops = new HashSet<>();
        for (RideStop stop : activeStops) {
            if (stop == null || stop.getBookingId() == null || stop.getStopType() == null) return -1;
            if (stop.getStopType() == StopType.DROP && !drops.add(stop.getBookingId())) return -1;
        }
        if (!drops.containsAll(deferredBookings)) return -1;
        try {
            return Math.addExact(unreservedSeats, (long) drops.size() - deferredBookings.size());
        } catch (ArithmeticException ex) {
            return -1;
        }
    }

    static boolean consumesLegacySeat(Boolean deferred) {
        return !Boolean.TRUE.equals(deferred);
    }

    static java.util.Optional<SeatSnapshot> calculate(List<RideStop> stops, Set<UUID> onboard, long capacity) {
        if (onboard == null || capacity < 0 || onboard.size() > capacity
                || !RouteOrderValidator.isPickupBeforeDrop(stops, onboard)) return java.util.Optional.empty();
        Set<UUID> occupants = new HashSet<>(onboard);
        long peak = occupants.size();
        long future = 0;
        for (RideStop stop : stops) {
            if (stop.getStopType() == StopType.PICKUP) {
                if (!occupants.add(stop.getBookingId()) || occupants.size() > capacity)
                    return java.util.Optional.empty();
                future++;
                peak = Math.max(peak, occupants.size());
            } else if (!occupants.remove(stop.getBookingId())) {
                return java.util.Optional.empty();
            }
        }
        if (!occupants.isEmpty()) return java.util.Optional.empty();
        return java.util.Optional.of(new SeatSnapshot(capacity, onboard.size(), future,
                capacity - onboard.size(), peak, capacity - peak));
    }
}
