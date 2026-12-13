package com.cabride.ride_service.Service;
import com.cabride.ride_service.Dto.Request.DriverLocationRequest;
import com.cabride.ride_service.Dto.Response.DriverLocationResponse;
import com.cabride.ride_service.Security.WebSocketPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import java.util.UUID;
@Service @RequiredArgsConstructor
public class DriverLocationService {
    private final LiveTrackingAccessService access;
    private final SimpMessagingTemplate messaging;
    private final DriverLocationCache cache;
    public void publish(UUID rideId, WebSocketPrincipal driver, DriverLocationRequest request) {
        long now = System.currentTimeMillis();
        if (request == null || !range(request.latitude(), -90, 90) || !range(request.longitude(), -180, 180) || request.timestamp() == null || request.timestamp() < now - 60000 || request.timestamp() > now + 10000 || !optional(request.accuracy(), 0, Double.MAX_VALUE) || !optional(request.speed(), 0, Double.MAX_VALUE) || !optional(request.heading(), 0, 360)) throw new IllegalArgumentException("Invalid GPS observation");
        var recipients = access.recipients(rideId, driver);
        var response = new DriverLocationResponse(rideId, request.latitude(), request.longitude(), request.accuracy(), request.speed(), request.heading(), request.timestamp());
        if (!cache.store(response)) return;
        recipients = access.recipients(rideId, driver);
        for (UUID user : recipients) messaging.convertAndSendToUser(user.toString(), "/queue/location", response);
    }
    private static boolean range(Double v, double min, double max) { return v != null && Double.isFinite(v) && v >= min && v <= max; }
    private static boolean optional(Double v, double min, double max) { return v == null || range(v,min,max); }
}
