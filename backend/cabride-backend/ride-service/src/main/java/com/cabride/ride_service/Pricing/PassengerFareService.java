package com.cabride.ride_service.Pricing;

import com.cabride.ride_service.Client.*;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Service.RideAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class PassengerFareService {
    private final RideBookingRepository bookings;
    private final RideStopRepository stops;
    private final RideFareSegmentRepository segments;
    private final RouteChangeProposalStopRepository proposalStops;
    private final RoutingProvider routing;
    private final RidePricingService pricing;
    @Value("${cabride.pricing.rate-per-km:15}") private BigDecimal rate;
    public record FareLine(UUID fromStopId, UUID toStopId, Long routeVersion, BigDecimal amount, boolean settled) {}
    public record Fare(UUID bookingId, BigDecimal estimatedTotal, BigDecimal settledTotal, BigDecimal finalFare, List<FareLine> segments) {}
    public record Preview(UUID bookingId, Long baseVersion, Long proposedVersion, BigDecimal currentFare, BigDecimal proposedFare) {}
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    public Fare fare(Ride ride, UUID bookingId, UUID passengerId) {
        RideBooking booking = bookings.findById(bookingId).filter(b -> ride.getId().equals(b.getRideId()) && passengerId.equals(b.getPassengerId())).orElseThrow(RideAccessService::denied);
        if (!List.of(BookingStatus.CONFIRMED, BookingStatus.COMPLETED).contains(booking.getStatus())) throw RideAccessService.denied();
        if (ride.getStatus()==RideStatus.ACCEPTED) {
            var quote = quote(currentStops(ride));
            return new Fare(bookingId, quote.bookingFares().getOrDefault(bookingId,ZERO), ZERO, null,List.of());
        }
        var rows = segments.findByRideId(ride.getId());
        if (rows.isEmpty()) throw new IllegalStateException("Fare ledger unavailable");
        List<FareLine> lines = new ArrayList<>();
        BigDecimal total=ZERO, settled=ZERO;
        for (var row: rows) {
            if (row.getSettledAt()==null && !Objects.equals(row.getRouteVersion(),ride.getRouteVersion())) continue;
            BigDecimal amount=row.getAllocations().get(bookingId.toString());
            if (amount==null) continue;
            boolean done=row.getSettledAt()!=null;
            lines.add(new FareLine(row.getFromStopId(),row.getToStopId(),row.getRouteVersion(),amount,done));
            total=total.add(amount);
            if(done) settled=settled.add(amount);
        }
        return new Fare(bookingId,total,settled,booking.getStatus()==BookingStatus.COMPLETED?booking.getFare():null,List.copyOf(lines));
    }

    public List<Preview> preview(Ride ride, RouteChangeProposal proposal, UUID passengerId) {
        if (!ride.getId().equals(proposal.getRideId()) || (ride.getStatus()!=RideStatus.ACCEPTED && ride.getStatus()!=RideStatus.IN_PROGRESS) || proposal.getStatus()!=RouteChangeProposalStatus.PENDING || !Objects.equals(ride.getRouteVersion(),proposal.getBaseRouteVersion()) || !proposal.getExpiresAt().isAfter(java.time.LocalDateTime.now())) throw new com.cabride.ride_service.Exception.RideConflictException("Proposal is not eligible for a fare preview");
        var current=ride.getStatus()==RideStatus.ACCEPTED ? quote(currentStops(ride)).bookingFares() : ledgerTotals(ride);
        List<RideStop> proposed=proposalStops.findByProposalIdOrderBySequenceAsc(proposal.getId()).stream().map(s -> {
            RideStop stop=new RideStop();
            stop.setBookingId(s.getBookingId()); stop.setSequence(s.getSequence()); stop.setStopType(s.getStopType()); stop.setStatus(s.getStatus()); stop.setLatitude(s.getLatitude()); stop.setLongitude(s.getLongitude()); return stop;
        }).toList();
        var next=ride.getStatus()==RideStatus.ACCEPTED ? quote(proposed).bookingFares() : ongoingTotals(ride, proposed);
        return bookings.findByRideId(ride.getId()).stream().filter(b -> passengerId.equals(b.getPassengerId()) && (b.getStatus()==BookingStatus.CONFIRMED || b.getId().equals(proposal.getRequestingBookingId())))
                .map(b -> new Preview(b.getId(),proposal.getBaseRouteVersion(),proposal.getProposedRouteVersion(),current.get(b.getId()),next.get(b.getId()))).toList();
    }
    private Map<UUID,BigDecimal> ledgerTotals(Ride ride) {
        var rows=segments.findByRideId(ride.getId());
        if(rows.isEmpty()) throw new IllegalStateException("Fare ledger unavailable");
        Map<UUID,BigDecimal> totals=new HashMap<>();
        for(var row:rows) if(row.getSettledAt()!=null || Objects.equals(row.getRouteVersion(),ride.getRouteVersion()))
            row.getAllocations().forEach((id,amount)->totals.merge(UUID.fromString(id),amount,BigDecimal::add));
        return totals;
    }
    private Map<UUID,BigDecimal> ongoingTotals(Ride ride,List<RideStop> proposed) {
        Map<UUID,BigDecimal> totals=new HashMap<>();
        var rows=segments.findByRideId(ride.getId());
        if(rows.isEmpty()) throw new IllegalStateException("Fare ledger unavailable");
        for(var row:rows) if(row.getSettledAt()!=null)
            row.getAllocations().forEach((id,amount)->totals.merge(UUID.fromString(id),amount,BigDecimal::add));
        var plan=pricing.remaining(proposed,routing,rate);
        plan.quote().bookingFares().forEach((id,amount)->totals.merge(id,amount,BigDecimal::add));
        return totals;
    }
    private List<RideStop> currentStops(Ride ride) {
        Set<UUID> confirmed=new HashSet<>();
        bookings.findByRideId(ride.getId()).stream().filter(b -> b.getStatus()==BookingStatus.CONFIRMED).forEach(b -> confirmed.add(b.getId()));
        return stops.findByRideIdOrderBySequenceAsc(ride.getId()).stream().filter(s -> confirmed.contains(s.getBookingId())).toList();
    }
    private SegmentPricingCalculator.Quote quote(List<RideStop> ordered) {
        if(ordered.size()<2) throw new IllegalStateException("Route requires at least two stops");
        var route=routing.calculateRoute(ordered.stream().map(s -> new Coordinate(s.getLongitude(),s.getLatitude())).toList());
        return pricing.estimate(ordered,route,rate);
    }
}
