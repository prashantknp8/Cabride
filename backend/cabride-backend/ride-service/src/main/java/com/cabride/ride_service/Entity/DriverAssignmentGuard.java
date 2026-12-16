package com.cabride.ride_service.Entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import java.util.UUID;
import static java.sql.Types.CHAR;

/** Permanent per-driver mutex row; never delete while assignment is possible. */
@Entity
@Table(name = "driver_assignment_guards")
public class DriverAssignmentGuard {
    @Id
    @JdbcTypeCode(CHAR)
    @Column(name = "driver_id", columnDefinition = "CHAR(36)", nullable = false)
    private UUID driverId;

    protected DriverAssignmentGuard() {}
}
