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
    public record Remaining(List<RideStop> stops, SegmentPricingCalculator.Quote quote) {}

    /** Reprice unsettled legs from the last completed stop, never settled history. */
    public Remaining remaining(List<RideStop> ordered, com.cabride.ride_service.Client.RoutingProvider routing, BigDecimal rate) {
        var active=ordered.stream().filter(s->s.getStatus()!=StopStatus.SKIPPED).toList();
        int anchor=-1;
        Set<UUID> onboard=new HashSet<>();
        for(int i=0;i<active.size();i++) {
            var s=active.get(i);
            if(s.getStatus()!=StopStatus.COMPLETED) break;
            if(s.getStopType()==StopType.PICKUP) onboard.add(s.getBookingId());
            else onboard.remove(s.getBookingId());
            anchor=i;
        }
        if(anchor<0) throw new IllegalStateException("Ongoing fare requires a completed stop");
        var first=active.get(anchor);
        // The calculator applies the anchor event itself.
        if(first.getStopType()==StopType.PICKUP) onboard.remove(first.getBookingId());
        else onboard.add(first.getBookingId());
        var suffix=List.copyOf(active.subList(anchor,active.size()));
        if(suffix.size()<2 || suffix.subList(1,suffix.size()).stream().anyMatch(s->s.getStatus()==StopStatus.COMPLETED))
            throw new IllegalStateException("Invalid remaining fare route");
        var route=routing.calculateRoute(suffix.stream().map(s->new com.cabride.ride_service.Client.Coordinate(s.getLongitude(),s.getLatitude())).toList());
        var quote=calculator.calculate(suffix.stream().map(s->new SegmentPricingCalculator.Stop(s.getBookingId(),s.getStopType()==StopType.PICKUP)).toList(),
                route.getLegs().stream().map(l->BigDecimal.valueOf(l.getDistanceMeters())).toList(),rate,onboard);
        return new Remaining(suffix,quote);
    }
}
