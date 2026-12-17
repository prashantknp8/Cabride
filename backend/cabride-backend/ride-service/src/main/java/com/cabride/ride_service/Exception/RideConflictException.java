package com.cabride.ride_service.Exception;

/** Expected business-state conflict; message is safe for API clients. */
public class RideConflictException extends IllegalStateException {
    public RideConflictException(String message) { super(message); }
}
