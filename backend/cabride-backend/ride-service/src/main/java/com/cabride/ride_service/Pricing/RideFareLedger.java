package com.cabride.ride_service.Pricing;

import com.cabride.ride_service.Client.*;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service @RequiredArgsConstructor
public class RideFareLedger {
    private final RideFareSegmentRepository segments;
    private final RideStopRepository stops;
    private final RideBookingRepository bookings;
    private final RoutingProvider routing;
    private final RidePricingService pricing;
    @Value("${cabride.pricing.rate-per-km:15}") private BigDecimal rate;

    /** Caller holds the ride write lock. Only install pricing for an unstarted ride. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void initialize(Ride ride) {
        if (ride.getStatus()!=RideStatus.ACCEPTED) throw new IllegalStateException("Ride must be accepted");
        if (!segments.findByRideId(ride.getId()).isEmpty()) throw new IllegalStateException("Fare plan already exists");
        Set<UUID> confirmed = new HashSet<>();
        bookings.findByRideId(ride.getId()).stream().filter(b -> b.getStatus()==BookingStatus.CONFIRMED)
                .forEach(b -> confirmed.add(b.getId()));
        List<RideStop> ordered = stops.findByRideIdOrderBySequenceAsc(ride.getId()).stream()
                .filter(s -> confirmed.contains(s.getBookingId())).toList();
        if (ordered.size()<2) throw new IllegalStateException("Fare plan requires pickup and drop");
        RouteResult route = routing.calculateRoute(ordered.stream().map(s -> new Coordinate(s.getLongitude(),s.getLatitude())).toList());
        var quote = pricing.estimate(ordered,route,rate);
        for (var leg : quote.segments()) {
            RideFareSegment row = new RideFareSegment();
            row.setRideId(ride.getId()); row.setRouteVersion(ride.getRouteVersion());
            row.setFromStopId(ordered.get(leg.index()).getId());
            row.setToStopId(ordered.get(leg.index()+1).getId());
            row.setDistanceMeters(leg.distanceMeters()); row.setCost(leg.cost());
            leg.allocations().forEach((id,amount)->row.getAllocations().put(id.toString(),amount));
            segments.save(row);
        }
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public void replan(Ride ride) {
        var rows=segments.findByRideId(ride.getId());
        if(rows.isEmpty()) throw new IllegalStateException("Fare ledger unavailable");
        var plan=pricing.remaining(stops.findByRideIdOrderBySequenceAsc(ride.getId()),routing,rate);
        var unsettled=rows.stream().filter(r->r.getSettledAt()==null).toList();
        segments.deleteAll(unsettled);
        segments.flush();
        for(var leg:plan.quote().segments()) {
            var row=new RideFareSegment();
            row.setRideId(ride.getId()); row.setRouteVersion(ride.getRouteVersion());
            row.setFromStopId(plan.stops().get(leg.index()).getId());
            row.setToStopId(plan.stops().get(leg.index()+1).getId());
            row.setDistanceMeters(leg.distanceMeters()); row.setCost(leg.cost());
            leg.allocations().forEach((id,amount)->row.getAllocations().put(id.toString(),amount));
            segments.save(row);
        }
    }

    /** Settle the incoming leg once, before completing the destination stop. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void settle(Ride ride, RideStop stop) {
        var incoming = segments.findByRideIdAndToStopId(ride.getId(),stop.getId());
        if (incoming.isEmpty()) {
            var plan = segments.findByRideId(ride.getId());
            if (plan.isEmpty() || plan.stream().noneMatch(s -> s.getFromStopId().equals(stop.getId())))
                throw new IllegalStateException("Missing fare plan; legacy rides require migration");
            if (plan.stream().anyMatch(s -> s.getSettledAt()!=null)) throw new IllegalStateException("Missing incoming segment");
            return; // first pickup, no incoming charge
        }
        RideFareSegment row = incoming.get();
        if (row.getSettledAt()!=null) return;
        if (!Objects.equals(row.getRouteVersion(),ride.getRouteVersion())) throw new IllegalStateException("Stale fare plan");
        RideStop origin = stops.findById(row.getFromStopId()).orElseThrow();
        if (origin.getStatus()!=StopStatus.COMPLETED) throw new IllegalStateException("Previous stop incomplete");
        row.setSettledAt(LocalDateTime.now());
        segments.save(row);
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public BigDecimal finalizedFare(UUID rideId, UUID bookingId) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (RideFareSegment row : segments.findByRideId(rideId)) {
            BigDecimal share = row.getAllocations().get(bookingId.toString());
            if (share==null) continue;
            if (row.getSettledAt()==null) throw new IllegalStateException("Passenger has unsettled segments");
            total=total.add(share);
        }
        return total;
    }
}
