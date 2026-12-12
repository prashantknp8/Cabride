package com.cabride.ride_service.Entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static java.sql.Types.CHAR;

@Entity
@Table(name="ride_fare_segments", uniqueConstraints=@UniqueConstraint(columnNames={"ride_id","to_stop_id"}))
@Getter @Setter @NoArgsConstructor
public class RideFareSegment {
    @Id @GeneratedValue(strategy=GenerationType.UUID) @JdbcTypeCode(CHAR)
    @Column(columnDefinition="CHAR(36)") private UUID id;
    @JdbcTypeCode(CHAR) @Column(name="ride_id", nullable=false, columnDefinition="CHAR(36)") private UUID rideId;
    @JdbcTypeCode(CHAR) @Column(nullable=false, columnDefinition="CHAR(36)") private UUID fromStopId;
    @JdbcTypeCode(CHAR) @Column(name="to_stop_id", nullable=false, columnDefinition="CHAR(36)") private UUID toStopId;
    @Column(nullable=false) private Long routeVersion;
    @Column(nullable=false, precision=19, scale=6) private BigDecimal distanceMeters;
    @Column(nullable=false, precision=19, scale=2) private BigDecimal cost;
    private LocalDateTime settledAt;
    @ElementCollection
    @CollectionTable(name="ride_fare_allocations", joinColumns=@JoinColumn(name="segment_id"))
    @MapKeyColumn(name="booking_id", length=36)
    @Column(name="amount", nullable=false, precision=19, scale=2)
    private Map<String, BigDecimal> allocations = new HashMap<>();
}
