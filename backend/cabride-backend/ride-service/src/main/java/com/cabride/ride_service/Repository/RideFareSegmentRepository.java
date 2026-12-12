package com.cabride.ride_service.Repository;
import com.cabride.ride_service.Entity.RideFareSegment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface RideFareSegmentRepository extends JpaRepository<RideFareSegment, UUID> {
    List<RideFareSegment> findByRideId(UUID rideId);
    Optional<RideFareSegment> findByRideIdAndToStopId(UUID rideId, UUID toStopId);
}
