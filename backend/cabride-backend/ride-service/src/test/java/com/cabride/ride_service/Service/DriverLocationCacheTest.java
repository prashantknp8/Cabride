package com.cabride.ride_service.Service;
import com.cabride.ride_service.Dto.Response.DriverLocationResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class DriverLocationCacheTest {
    @Test void staleObservationDoesNotReachRedis() {
        var redis = mock(StringRedisTemplate.class);
        var cache = new DriverLocationCache(redis, new ObjectMapper());
        assertFalse(cache.store(new DriverLocationResponse(UUID.randomUUID(), 26, 80, null, null, null, System.currentTimeMillis()-61000)));
        verifyNoInteractions(redis);
    }
}
