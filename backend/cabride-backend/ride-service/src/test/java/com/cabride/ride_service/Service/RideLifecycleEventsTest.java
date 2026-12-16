package com.cabride.ride_service.Service;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent.Type;
import com.cabride.ride_service.Entity.RideRequest;
import com.cabride.ride_service.Repository.RideBookingRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class RideLifecycleEventsTest {
    @Test void deliveryRequiresSuccessfulTransactionCommit() throws Exception {
        var listener = RideLifecycleEvents.class
                .getMethod("deliver", RideLifecycleEvents.Delivery.class)
                .getAnnotation(org.springframework.transaction.event.TransactionalEventListener.class);
        assertNotNull(listener);
        assertEquals(org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT, listener.phase());
        assertFalse(listener.fallbackExecution());
    }
    @Test void requestQueuesPrivateDeliveryWithoutSendingImmediately() {
        var publisher = mock(ApplicationEventPublisher.class);
        var messaging = mock(SimpMessagingTemplate.class);
        var service = new RideLifecycleEvents(publisher, mock(RideBookingRepository.class), messaging, mock(SimpUserRegistry.class));
        UUID passenger = UUID.randomUUID();
        var request = RideRequest.builder().id(UUID.randomUUID()).passengerId(passenger).build();
        service.request(Type.RIDE_REQUESTED, request);
        verifyNoInteractions(messaging);
        var capture = ArgumentCaptor.forClass(RideLifecycleEvents.Delivery.class);
        verify(publisher).publishEvent(capture.capture());
        assertEquals(Set.of(passenger), capture.getValue().passengers());
        service.deliver(capture.getValue());
        verify(messaging).convertAndSendToUser(passenger.toString(), "/queue/events", capture.getValue().event());
        verifyNoMoreInteractions(messaging);
    }
    @Test void consentRequestTargetsOnlyRequiredPassenger() {
        var publisher = mock(ApplicationEventPublisher.class);
        var messaging = mock(SimpMessagingTemplate.class);
        var service = new RideLifecycleEvents(publisher, mock(RideBookingRepository.class), messaging, mock(SimpUserRegistry.class));
        UUID passenger = UUID.randomUUID();
        var ride = mock(com.cabride.ride_service.Entity.Ride.class);
        var proposal = mock(com.cabride.ride_service.Entity.RouteChangeProposal.class);
        UUID proposalId = UUID.randomUUID();
        when(proposal.getId()).thenReturn(proposalId);
        service.proposal(Type.CONSENT_REQUESTED, ride, proposal, Set.of(passenger), false);
        var capture = ArgumentCaptor.forClass(RideLifecycleEvents.Delivery.class);
        verify(publisher).publishEvent(capture.capture());
        assertEquals(Set.of(passenger), capture.getValue().passengers());
        assertNull(capture.getValue().driverId());
        assertEquals(proposalId, capture.getValue().event().proposalId());
        verifyNoInteractions(messaging);
    }
    @Test void deliveryFailureDoesNotEscape() {
        var messaging = mock(SimpMessagingTemplate.class);
        var service = new RideLifecycleEvents(mock(ApplicationEventPublisher.class), mock(RideBookingRepository.class), messaging, mock(SimpUserRegistry.class));
        UUID passenger = UUID.randomUUID();
        var event = new RideLifecycleEvent(UUID.randomUUID(), Type.RIDE_STARTED, UUID.randomUUID(), null, null, 1L);
        doThrow(new IllegalStateException()).when(messaging).convertAndSendToUser(passenger.toString(), "/queue/events", event);
        assertDoesNotThrow(() -> service.deliver(new RideLifecycleEvents.Delivery(event, Set.of(passenger), null)));
    }
}
