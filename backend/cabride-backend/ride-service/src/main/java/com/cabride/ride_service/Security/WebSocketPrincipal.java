package com.cabride.ride_service.Security;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;
public record WebSocketPrincipal(UUID userId, UUID driverId, String role, Instant expiresAt) implements Principal {
    public String getName() { return userId.toString(); }
}
