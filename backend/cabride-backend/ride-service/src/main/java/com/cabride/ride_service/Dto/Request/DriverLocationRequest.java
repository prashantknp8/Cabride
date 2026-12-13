package com.cabride.ride_service.Dto.Request;
public record DriverLocationRequest(Double latitude, Double longitude, Double accuracy, Double speed, Double heading, Long timestamp) {}
