package com.cabride.ride_service.Service;

import com.cabride.ride_service.Dto.Response.DriverLocationResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service @RequiredArgsConstructor
public class DriverLocationCache {
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private static final DefaultRedisScript<Long> STORE = new DefaultRedisScript<>("""
        local old = redis.call('HGET', KEYS[1], 'timestamp')
        if old and tonumber(old) >= tonumber(ARGV[1]) then return 0 end
        redis.call('HSET', KEYS[1], 'timestamp', ARGV[1], 'payload', ARGV[2])
        redis.call('PEXPIRE', KEYS[1], ARGV[3])
        return 1
        """, Long.class);
    private String key(UUID rideId) { return "cabride:ride:location:" + rideId; }
    public boolean store(DriverLocationResponse location) {
        long ttl = Math.min(60000L, location.timestamp() + 60000L - System.currentTimeMillis());
        if (ttl <= 0) return false;
        try {
            return Long.valueOf(1).equals(redis.execute(STORE, List.of(key(location.rideId())),
                Long.toString(location.timestamp()), mapper.writeValueAsString(location), Long.toString(ttl)));
        } catch (JsonProcessingException e) { throw new IllegalStateException("Location serialization failed", e); }
    }
    public void delete(UUID rideId) { redis.delete(key(rideId)); }
    public Optional<DriverLocationResponse> latest(UUID rideId) {
        Object value = redis.opsForHash().get(key(rideId), "payload");
        if (value == null) return Optional.empty();
        try {
            var location = mapper.readValue(value.toString(), DriverLocationResponse.class);
            return rideId.equals(location.rideId()) && location.timestamp() > System.currentTimeMillis() - 60000L ? Optional.of(location) : Optional.empty();
        } catch (JsonProcessingException e) { throw new IllegalStateException("Location deserialization failed", e); }
    }
}
