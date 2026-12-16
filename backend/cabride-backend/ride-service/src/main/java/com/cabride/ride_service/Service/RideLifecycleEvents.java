package com.cabride.ride_service.Service;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent.Type;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.BookingStatus;
import com.cabride.ride_service.Repository.RideBookingRepository;
import com.cabride.ride_service.Security.WebSocketPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import java.util.*;
import java.time.Instant;

@Service @RequiredArgsConstructor @Slf4j
public class RideLifecycleEvents {
    private final ApplicationEventPublisher publisher;
    private final RideBookingRepository bookings;
    private final SimpMessagingTemplate messaging;
    private final SimpUserRegistry users;
    public record Delivery(RideLifecycleEvent event, Set<UUID> passengers, UUID driverId) {}
    public void request(Type type, RideRequest request) {
        emit(type, null, request.getId(), null, Set.of(request.getPassengerId()), request.getAcceptedDriverId());
    }
    public void ride(Type type, Ride ride) {
        Set<UUID> recipients = new HashSet<>();
        for (RideBooking b : bookings.findByRideId(ride.getId())) {
            if (b.getStatus() == BookingStatus.CONFIRMED || (type == Type.RIDE_COMPLETED && b.getStatus() == BookingStatus.COMPLETED)) recipients.add(b.getPassengerId());
        }
        publisher.publishEvent(new Delivery(new RideLifecycleEvent(UUID.randomUUID(), type, ride.getId(), null, null, System.currentTimeMillis(), null, ride.getRouteVersion()), Set.copyOf(recipients), ride.getDriverId()));
    }
    public void booking(Type type, Ride ride, RideBooking booking) {
        emit(type, ride.getId(), booking.getRideRequestId(), booking.getId(), Set.of(booking.getPassengerId()), ride.getDriverId());
    }
    public void proposal(Type type, Ride ride, RouteChangeProposal proposal, Set<UUID> passengers, boolean notifyDriver) {
        publisher.publishEvent(new Delivery(new RideLifecycleEvent(UUID.randomUUID(), type,
                ride.getId(), null, proposal.getRequestingBookingId(), System.currentTimeMillis(),
                proposal.getId(), proposal.getProposedRouteVersion()), Set.copyOf(passengers),
                notifyDriver ? ride.getDriverId() : null));
    }
    private void emit(Type type, UUID ride, UUID request, UUID booking, Set<UUID> passengers, UUID driver) {
        publisher.publishEvent(new Delivery(new RideLifecycleEvent(UUID.randomUUID(), type, ride, request, booking, System.currentTimeMillis()), Set.copyOf(passengers), driver));
    }
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = false)
    public void deliver(Delivery delivery) {
        Set<UUID> recipients = new HashSet<>(delivery.passengers());
        try {
            if (delivery.driverId() != null) for (var user : users.getUsers()) {
                if (user.getPrincipal() instanceof Authentication auth && auth.isAuthenticated() && auth.getPrincipal() instanceof WebSocketPrincipal p && "DRIVER".equals(p.role()) && delivery.driverId().equals(p.driverId()) && p.expiresAt().isAfter(Instant.now())) recipients.add(p.userId());
            }
        } catch (RuntimeException ex) { log.warn("Lifecycle driver lookup failed", ex); }
        for (UUID recipient : recipients) {
            try { messaging.convertAndSendToUser(recipient.toString(), "/queue/events", delivery.event()); }
            catch (RuntimeException ex) { log.warn("Lifecycle delivery failed for event {}", delivery.event().eventId(), ex); }
        }
    }
}
