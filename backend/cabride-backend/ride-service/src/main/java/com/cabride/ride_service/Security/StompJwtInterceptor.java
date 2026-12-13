package com.cabride.ride_service.Security;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class StompJwtInterceptor implements ChannelInterceptor {
    private final JwtService jwtService;
    private final com.cabride.ride_service.Service.RideAccessService rideAccess;
    private final SessionExpiryRegistry sessions;
    private static final String EXPIRY = "cabride.jwt.expiry";

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var headers = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (headers == null) throw denied();
        var command = headers.getCommand();
        if (command == StompCommand.DISCONNECT) { sessions.remove(headers.getSessionId()); return message; }
        if (command == StompCommand.CONNECT || command == StompCommand.STOMP) {
            try {
                String bearer = headers.getFirstNativeHeader("Authorization");
                if (bearer == null || !bearer.startsWith("Bearer ")) throw denied();
                var claims = jwtService.extractAllClaims(bearer.substring(7));
                UUID id = UUID.fromString(claims.get("userId", String.class));
                String role = claims.get("role", String.class);
                if (!List.of("CUSTOMER", "DRIVER").contains(role)) throw denied();
                if (claims.getExpiration() == null || !claims.getExpiration().toInstant().isAfter(Instant.now())) throw denied();
                var attributes = headers.getSessionAttributes();
                if (attributes == null) throw denied();
                attributes.put(EXPIRY, claims.getExpiration().toInstant());
                var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role));
                UUID driverId = "DRIVER".equals(role) ? rideAccess.driverId(new UsernamePasswordAuthenticationToken(id.toString(), null, authorities), bearer) : null;
                if ("DRIVER".equals(role) && driverId == null) throw denied();
                headers.setUser(new UsernamePasswordAuthenticationToken(new WebSocketPrincipal(id, driverId, role, claims.getExpiration().toInstant()), null, authorities));
                sessions.put(headers.getSessionId(), claims.getExpiration().toInstant());
                headers.removeNativeHeader("Authorization");
                return message;
            } catch (RuntimeException ex) { throw denied(); }
        }
        var attributes = headers.getSessionAttributes();
        if (!(headers.getUser() instanceof UsernamePasswordAuthenticationToken auth) || !auth.isAuthenticated()
                || attributes == null || !(attributes.get(EXPIRY) instanceof Instant expiry)
                || !expiry.isAfter(Instant.now())) throw denied();
        if (command == null || command == StompCommand.UNSUBSCRIBE) return message;
        // Only private user events are exposed in this batch. Ride topics and SEND
        // remain denied until location publishing and participant checks are installed.
        if (command == StompCommand.SUBSCRIBE && ("/user/queue/events".equals(headers.getDestination()) || "/user/queue/location".equals(headers.getDestination()))) return message;
        if (command == StompCommand.SEND && auth.getPrincipal() instanceof WebSocketPrincipal principal && principal.driverId() != null && headers.getDestination() != null && headers.getDestination().matches("/app/rides/[0-9a-fA-F-]{36}/location")) return message;
        throw denied();
    }

    private static AccessDeniedException denied() {
        return new AccessDeniedException("STOMP access denied");
    }
}
