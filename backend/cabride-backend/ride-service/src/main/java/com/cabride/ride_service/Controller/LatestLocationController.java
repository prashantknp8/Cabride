package com.cabride.ride_service.Controller;
import com.cabride.ride_service.Dto.Response.DriverLocationResponse;
import com.cabride.ride_service.Service.DriverLocationCache;
import com.cabride.ride_service.Service.LiveTrackingAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController @RequiredArgsConstructor
public class LatestLocationController {
    private final DriverLocationCache cache;
    private final LiveTrackingAccessService access;
    @GetMapping("/api/rides/{rideId}/location")
    public ResponseEntity<DriverLocationResponse> latest(@PathVariable UUID rideId, Authentication auth, @RequestHeader("Authorization") String token) {
        access.requireReader(rideId, auth, token);
        try {
            var location = cache.latest(rideId);
            return location.isPresent() ? ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(location.get())
                : ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        } catch (DataAccessException e) { return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).build(); }
    }
}
