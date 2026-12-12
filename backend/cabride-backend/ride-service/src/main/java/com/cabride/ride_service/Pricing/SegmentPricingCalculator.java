package com.cabride.ride_service.Pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Pure fare calculation for a complete or remaining ordered route. */
public final class SegmentPricingCalculator {
    public record Stop(UUID bookingId, boolean pickup) {
        public Stop { Objects.requireNonNull(bookingId); }
    }
    public record Segment(int index, BigDecimal distanceMeters, BigDecimal cost,
                          Map<UUID, BigDecimal> allocations) {}
    public record Quote(List<Segment> segments, Map<UUID, BigDecimal> bookingFares,
                        BigDecimal total) {}

    public Quote calculate(List<Stop> stops, List<BigDecimal> distancesMeters,
                           BigDecimal ratePerKm, Set<UUID> initiallyOnboard) {
        Objects.requireNonNull(stops);
        Objects.requireNonNull(distancesMeters);
        Objects.requireNonNull(ratePerKm);
        if (ratePerKm.signum() < 0 || stops.isEmpty() || distancesMeters.size() != stops.size() - 1)
            throw new IllegalArgumentException("Invalid rate or route leg count");
        // Initially onboard bookings require a first anchor outside this model;
        // this calculator starts at the first supplied stop, after its event.
        Set<UUID> onboard = new TreeSet<>(Objects.requireNonNull(initiallyOnboard));
        Set<UUID> seen = new HashSet<>(onboard);
        Map<UUID, BigDecimal> fares = new TreeMap<>();
        onboard.forEach(id -> fares.put(id, BigDecimal.ZERO.setScale(2)));
        List<Segment> segments = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (int i = 0; i < stops.size(); i++) {
            Stop stop = stops.get(i);
            UUID id = stop.bookingId();
            if (stop.pickup()) {
                if (!seen.add(id) || !onboard.add(id)) throw new IllegalArgumentException("Duplicate pickup");
                fares.put(id, BigDecimal.ZERO.setScale(2));
            } else if (!onboard.remove(id)) {
                throw new IllegalArgumentException("Drop without onboard booking");
            }
            if (i == distancesMeters.size()) break;
            BigDecimal distance = Objects.requireNonNull(distancesMeters.get(i));
            if (distance.signum() < 0) throw new IllegalArgumentException("Negative distance");
            BigDecimal cost = onboard.isEmpty() ? BigDecimal.ZERO.setScale(2) :
                    distance.multiply(ratePerKm).movePointLeft(3).setScale(2, RoundingMode.HALF_UP);
            Map<UUID, BigDecimal> allocations = new LinkedHashMap<>();
            if (!onboard.isEmpty()) {
                BigDecimal cents = cost.movePointRight(2);
                BigDecimal[] split = cents.divideAndRemainder(BigDecimal.valueOf(onboard.size()));
                int remainder = split[1].intValueExact();
                for (UUID passenger : onboard) {
                    BigDecimal share = split[0].add(remainder-- > 0 ? BigDecimal.ONE : BigDecimal.ZERO).movePointLeft(2).setScale(2);
                    allocations.put(passenger, share);
                    fares.merge(passenger, share, BigDecimal::add);
                }
            }
            segments.add(new Segment(i, distance, cost, Map.copyOf(allocations)));
            total = total.add(cost);
        }
        if (!onboard.isEmpty()) throw new IllegalArgumentException("Route ends with onboard bookings");
        return new Quote(List.copyOf(segments), Map.copyOf(fares), total);
    }
}
