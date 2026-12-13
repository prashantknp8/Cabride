package com.cabride.ride_service.Security;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.CloseStatus;
import java.time.Instant;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class SessionExpiryRegistryTest {
    @Test void closesExpiredSocket() throws Exception {
        var registry = new SessionExpiryRegistry();
        var socket = mock(WebSocketSession.class);
        when(socket.getId()).thenReturn("expired");
        registry.opened(socket);
        registry.put("expired", Instant.now().minusSeconds(1));
        registry.closeExpired();
        verify(socket).close(CloseStatus.POLICY_VIOLATION);
        assertFalse(registry.active("expired"));
    }
}
