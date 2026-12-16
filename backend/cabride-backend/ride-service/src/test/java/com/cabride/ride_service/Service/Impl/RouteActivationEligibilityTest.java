package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Enums.RideStatus;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteActivationEligibilityTest {
    @Test void acceptedRideRemainsEligible() {
        assertDoesNotThrow(() -> RouteChangeProposalServiceImpl.validateActivationRideStatus(RideStatus.ACCEPTED));
    }
    @Test void optInAllowsOnlyActiveRideStatuses() {
        for (RideStatus status : RideStatus.values()) {
            if (status == RideStatus.ACCEPTED || status == RideStatus.IN_PROGRESS) {
                assertDoesNotThrow(() -> RouteChangeProposalServiceImpl.validateActivationRideStatus(status, true));
            } else {
                assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateActivationRideStatus(status, true));
            }
        }
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateActivationRideStatus(null, true));
    }
    @Test void allOtherStatusesAreBlocked() {
        for (RideStatus status : RideStatus.values()) {
            if (status != RideStatus.ACCEPTED) {
                assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateActivationRideStatus(status));
            }
        }
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateActivationRideStatus(null));
    }
}
