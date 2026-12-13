package com.cabride.ride_service.Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent.Type;
@Component @RequiredArgsConstructor @Slf4j
public class RideLocationCleanup {
    private final DriverLocationCache cache;
    @TransactionalEventListener
    public void completed(RideLifecycleEvents.Delivery delivery) {
        var event = delivery.event();
        if (event.type() == Type.RIDE_COMPLETED || event.type() == Type.RIDE_CANCELLED) {
            try { cache.delete(event.rideId()); }
            catch (RuntimeException ex) { log.warn("Location cleanup failed for ride {}", event.rideId(), ex); }
        }
    }
}
