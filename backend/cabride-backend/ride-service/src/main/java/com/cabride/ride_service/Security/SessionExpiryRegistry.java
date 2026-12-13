package com.cabride.ride_service.Security;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.context.event.EventListener;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
@Component
public class SessionExpiryRegistry {
    private final ConcurrentHashMap<String, Instant> expiries = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, org.springframework.web.socket.WebSocketSession> sockets = new ConcurrentHashMap<>();
    public void opened(org.springframework.web.socket.WebSocketSession socket) { sockets.put(socket.getId(), socket); }
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 1000)
    public void closeExpired() {
        expiries.forEach((id, expiry) -> {
            if (!expiry.isAfter(Instant.now())) {
                var socket = sockets.get(id);
                if (socket != null) {
                    try { socket.close(org.springframework.web.socket.CloseStatus.POLICY_VIOLATION); }
                    catch (java.io.IOException ex) { return; }
                }
                remove(id);
            }
        });
    }
    public void put(String id, Instant expiry) { if (id != null) expiries.put(id, expiry); }
    public void remove(String id) { if (id != null) { expiries.remove(id); sockets.remove(id); } }
    public boolean active(String id) { Instant expiry = id == null ? null : expiries.get(id); return expiry != null && expiry.isAfter(Instant.now()); }
    @EventListener public void disconnected(SessionDisconnectEvent event) { remove(event.getSessionId()); }
}
