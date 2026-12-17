package com.cabride.ride_service.Security;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationFilterTest {
    private final JwtService jwt = mock(JwtService.class);
    private final UUID user = UUID.randomUUID();

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private void run(String role, Date expiry) throws Exception {
        Claims claims = mock(Claims.class);
        when(claims.get("userId", String.class)).thenReturn(user.toString());
        when(claims.get("role", String.class)).thenReturn(role);
        when(claims.getExpiration()).thenReturn(expiry);
        when(jwt.extractAllClaims("token")).thenReturn(claims);
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer token");
        new JwtAuthenticationFilter(jwt).doFilter(request, new MockHttpServletResponse(), (req, res) -> {});
    }

    @Test void customerAccepted() throws Exception {
        run("CUSTOMER", Date.from(Instant.now().plusSeconds(60)));
        assertEquals(user.toString(), SecurityContextHolder.getContext().getAuthentication().getName());
    }
    @Test void driverAccepted() throws Exception {
        run("DRIVER", Date.from(Instant.now().plusSeconds(60)));
        assertEquals("ROLE_DRIVER", SecurityContextHolder.getContext().getAuthentication().getAuthorities().iterator().next().getAuthority());
    }
    @Test void unsupportedRoleRejected() throws Exception {
        run("ADMIN", Date.from(Instant.now().plusSeconds(60)));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void missingExpiryRejected() throws Exception {
        run("CUSTOMER", null);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
    @Test void expiredRejected() throws Exception {
        run("DRIVER", Date.from(Instant.now().minusSeconds(60)));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }
}
