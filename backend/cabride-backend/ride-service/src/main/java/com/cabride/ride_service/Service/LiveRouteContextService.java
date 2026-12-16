package com.cabride.ride_service.Service;

import com.cabride.ride_service.Client.Coordinate;
import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.StopStatus;
import com.cabride.ride_service.Enums.RideStatus;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideStopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;

/** Read-only routing snapshot; does not authorize or activate a booking. */
@Service
@RequiredArgsConstructor
public class LiveRouteContextService {
    private final RideRepository rides;
    private final RideStopRepository stops;
    private final DriverLocationCache locations;

    public record Context(Coordinate origin, long locationTimestamp,
                          List<RideStop> remainingStops, List<RideStop> finishedStops) {
        public Context(Coordinate origin, long locationTimestamp, List<RideStop> remainingStops) {
            this(origin, locationTimestamp, remainingStops, List.of());
        }
        public List<Coordinate> coordinates() {
            List<Coordinate> result = new ArrayList<>();
            result.add(origin);
            for (RideStop stop : remainingStops) {
                result.add(new Coordinate(stop.getLongitude(), stop.getLatitude()));
            }
            return List.copyOf(result);
        }
    }

    public Optional<Context> load(UUID rideId) {
        if (rideId == null || rides.findById(rideId)
                .filter(r -> r.getStatus() == RideStatus.IN_PROGRESS).isEmpty()) {
            return Optional.empty();
        }
        var location = locations.latest(rideId).orElse(null);
        long now = System.currentTimeMillis();
        if (location == null || !rideId.equals(location.rideId())
                || location.timestamp() <= now - 60000L
                || location.timestamp() > now + 10000L
                || !valid(location.latitude(), 90) || !valid(location.longitude(), 180)) {
            return Optional.empty();
        }
        List<RideStop> all = stops.findByRideIdOrderBySequenceAsc(rideId);
        List<RideStop> finished = all.stream().filter(s -> s.getStatus() == StopStatus.COMPLETED
                || s.getStatus() == StopStatus.SKIPPED).toList();
        List<RideStop> remaining = all.stream().filter(s -> s.getStatus() != StopStatus.COMPLETED
                        && s.getStatus() != StopStatus.SKIPPED).toList();
        if (remaining.isEmpty() || remaining.stream().anyMatch(s ->
                (s.getStatus() != StopStatus.PENDING && s.getStatus() != StopStatus.ARRIVED)
                || !valid(s.getLatitude(), 90) || !valid(s.getLongitude(), 180))) {
            return Optional.empty();
        }
        return Optional.of(new Context(new Coordinate(location.longitude(), location.latitude()),
                location.timestamp(), List.copyOf(remaining), finished));
    }

    private static boolean valid(Double value, double limit) {
        return value != null && Double.isFinite(value) && Math.abs(value) <= limit;
    }
}
