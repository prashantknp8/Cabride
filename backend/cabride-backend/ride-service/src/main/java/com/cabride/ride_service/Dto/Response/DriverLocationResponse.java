package com.cabride.ride_service.Dto.Response;
import java.util.UUID;
public record DriverLocationResponse(UUID rideId, double latitude, double longitude, Double accuracy, Double speed, Double heading, long timestamp) {}
