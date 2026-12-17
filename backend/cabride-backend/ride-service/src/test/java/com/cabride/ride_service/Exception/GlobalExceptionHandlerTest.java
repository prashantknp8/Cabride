package com.cabride.ride_service.Exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    @Test void expectedConflictExposesBusinessMessage() {
        var response = handler.handleConflict(new RideConflictException("Ride changed"));
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Ride changed", response.getBody().getMessage());
        assertFalse(response.getBody().isSuccess());
    }
    @Test void unexpectedStateDoesNotExposeInternalDetails() {
        var response = handler.handleUnexpectedState(new IllegalStateException("private database details"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertFalse(response.getBody().getMessage().contains("private database details"));
    }
    @Test void accessDeniedIsForbidden() {
        assertEquals(HttpStatus.FORBIDDEN, handler.handleAccessDenied(new org.springframework.security.access.AccessDeniedException("denied")).getStatusCode());
    }
}
