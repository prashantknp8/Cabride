package com.cabride.ride_service.Controller;
import com.cabride.ride_service.Dto.Request.DriverLocationRequest;
import com.cabride.ride_service.Security.WebSocketPrincipal;
import com.cabride.ride_service.Service.DriverLocationService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import java.security.Principal;
import java.util.UUID;
@Controller @RequiredArgsConstructor
public class RideLocationController {
    private final DriverLocationService locations;
    @MessageMapping("/rides/{rideId}/location")
    public void publish(@DestinationVariable UUID rideId, @Payload DriverLocationRequest request, Principal principal) {
        if (!(principal instanceof Authentication auth) || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof WebSocketPrincipal identity)) throw new AccessDeniedException("Location denied");
        locations.publish(rideId, identity, request);
    }
}
