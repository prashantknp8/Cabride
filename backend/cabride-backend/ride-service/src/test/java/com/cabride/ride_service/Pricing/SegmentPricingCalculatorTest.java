package com.cabride.ride_service.Pricing;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SegmentPricingCalculatorTest {
    private final SegmentPricingCalculator calculator = new SegmentPricingCalculator();
    private final UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3);
    private SegmentPricingCalculator.Stop pick(UUID id) { return new SegmentPricingCalculator.Stop(id, true); }
    private SegmentPricingCalculator.Stop drop(UUID id) { return new SegmentPricingCalculator.Stop(id, false); }
    private BigDecimal n(String value) { return new BigDecimal(value); }
    @Test void splitsByOccupancy() {
        var quote = calculator.calculate(List.of(pick(a), pick(b), pick(c), drop(c), drop(b), drop(a)),
                List.of(n("4000"), n("0"), n("6000"), n("5000"), n("0")), n("15"), Set.of());
        assertEquals(n("127.50"), quote.bookingFares().get(a));
        assertEquals(n("67.50"), quote.bookingFares().get(b));
        assertEquals(n("30.00"), quote.bookingFares().get(c));
        assertEquals(n("225.00"), quote.total());
    }
    @Test void preservesRoundingRemainder() {
        var quote = calculator.calculate(List.of(pick(a), pick(b), pick(c), drop(c), drop(b), drop(a)),
                List.of(n("0"), n("0"), n("1000"), n("0"), n("0")), n("1"), Set.of());
        assertEquals(n("0.34"), quote.bookingFares().get(a));
        assertEquals(n("0.33"), quote.bookingFares().get(b));
        assertEquals(n("1.00"), quote.bookingFares().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
    }
    @Test void rejectsDropBeforePickup() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(List.of(drop(a), pick(a)), List.of(n("100")), n("15"), Set.of()));
    }
    @Test void rejectsMissingLeg() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(List.of(pick(a), drop(a)), List.of(), n("15"), Set.of()));
    }
    @Test void rejectsNegativeDistance() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(List.of(pick(a), drop(a)), List.of(n("-1")), n("15"), Set.of()));
    }
    @Test void doesNotChargeEmptyVehicleLeg() {
        var quote = calculator.calculate(List.of(pick(a), drop(a), pick(b), drop(b)), List.of(n("1000"), n("2000"), n("1000")), n("15"), Set.of());
        assertEquals(n("30.00"), quote.total());
        assertEquals(n("0.00"), quote.segments().get(1).cost());
    }
}
