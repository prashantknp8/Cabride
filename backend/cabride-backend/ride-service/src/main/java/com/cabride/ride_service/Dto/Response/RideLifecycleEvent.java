package com.cabride.ride_service.Dto.Response;
import java.util.UUID;
public record RideLifecycleEvent(UUID eventId, Type type, UUID rideId, UUID requestId, UUID bookingId, long timestamp, UUID proposalId, Long routeVersion) {
    public RideLifecycleEvent(UUID eventId, Type type, UUID rideId, UUID requestId, UUID bookingId, long timestamp) {
        this(eventId, type, rideId, requestId, bookingId, timestamp, null, null);
    }
    public enum Type { RIDE_REQUESTED, RIDE_ACCEPTED, RIDE_STARTED, RIDE_COMPLETED, RIDE_CANCELLED, BOOKING_CONFIRMED, BOOKING_COMPLETED, BOOKING_CANCELLED, PROPOSAL_CREATED, CONSENT_REQUESTED, PROPOSAL_APPROVED, PROPOSAL_REJECTED, PROPOSAL_EXPIRED, PROPOSAL_SUPERSEDED, ROUTE_VERSION_CHANGED, FARE_UPDATED }
}
