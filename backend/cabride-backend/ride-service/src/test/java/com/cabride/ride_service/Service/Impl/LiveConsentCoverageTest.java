package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Entity.RideBooking;
import com.cabride.ride_service.Entity.PassengerConsent;
import com.cabride.ride_service.Enums.BookingStatus;
import com.cabride.ride_service.Enums.PassengerConsentStatus;
import com.cabride.ride_service.Enums.StopStatus;
import com.cabride.ride_service.Enums.StopType;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class LiveConsentCoverageTest {
    private RideStop drop(UUID booking, StopStatus status) {
        return RideStop.builder().bookingId(booking).stopType(StopType.DROP).status(status).build();
    }

    @Test void remainingDropsRequireConsentEvenWithoutEtaDelay() {
        UUID active = UUID.randomUUID(), arrived = UUID.randomUUID(), finished = UUID.randomUUID(), requester = UUID.randomUUID();
        assertEquals(Set.of(active, arrived), RouteChangeProposalServiceImpl.remainingPassengerBookings(
                List.of(drop(active, StopStatus.PENDING), drop(arrived, StopStatus.ARRIVED),
                        drop(finished, StopStatus.COMPLETED), drop(requester, StopStatus.PENDING)), requester));
    }

    @Test void missingBookingFailsClosed() {
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.remainingPassengerBookings(
                List.of(drop(null, StopStatus.PENDING)), UUID.randomUUID()));
    }
    @Test void liveApprovalMustMatchCurrentBookingAndPassenger() {
        UUID proposal = UUID.randomUUID(), ride = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID(), passenger = UUID.randomUUID();
        RideBooking booking = RideBooking.builder().id(bookingId).rideId(ride)
                .passengerId(passenger).status(BookingStatus.CONFIRMED).build();
        PassengerConsent consent = PassengerConsent.builder().proposalId(proposal)
                .bookingId(bookingId).passengerId(passenger)
                .status(PassengerConsentStatus.APPROVED).build();
        assertDoesNotThrow(() -> RouteChangeProposalServiceImpl.validateLiveConsentCoverage(
                proposal, ride, Set.of(bookingId), List.of(consent), id -> booking));
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateLiveConsentCoverage(
                proposal, ride, Set.of(bookingId), List.of(), id -> booking));
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateLiveConsentCoverage(
                proposal, ride, Set.of(bookingId), List.of(consent, consent), id -> booking));
        consent.setPassengerId(UUID.randomUUID());
        assertThrows(IllegalStateException.class, () -> RouteChangeProposalServiceImpl.validateLiveConsentCoverage(
                proposal, ride, Set.of(bookingId), List.of(consent), id -> booking));
    }
}
