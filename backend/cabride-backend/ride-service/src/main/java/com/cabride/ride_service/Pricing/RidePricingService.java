package com.cabride.ride_service.Pricing;

import com.cabride.ride_service.Client.RouteResult;
import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.StopType;
import com.cabride.ride_service.Enums.StopStatus;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.util.*;

@Service
public class RidePricingService {
    private final SegmentPricingCalculator calculator = new SegmentPricingCalculator();

    /** Estimate a complete, unstarted route. OSRM legs must use the same stop order. */
    public SegmentPricingCalculator.Quote estimate(List<RideStop> orderedStops, RouteResult route, BigDecimal ratePerKm) {
        Integer previous = null;
        for (RideStop stop : orderedStops) {
            if (stop.getSequence() == null || (previous != null && stop.getSequence() <= previous)
                    || stop.getStopType() == null || stop.getStatus() != StopStatus.PENDING) {
                throw new IllegalArgumentException("Expected ordered pending stops");
            }
            previous = stop.getSequence();
        }
        return calculator.calculate(orderedStops.stream().map(stop -> new SegmentPricingCalculator.Stop(
                        stop.getBookingId(), stop.getStopType() == StopType.PICKUP)).toList(),
                route.getLegs().stream().map(leg -> BigDecimal.valueOf(leg.getDistanceMeters())).toList(),
                ratePerKm, Set.of());
    }
}
