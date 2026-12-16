package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Dto.Request.CreateRouteChangeRequest;
import com.cabride.ride_service.Dto.Response.*;
import com.cabride.ride_service.Dto.Response.RideLifecycleEvent.Type;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Service.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
class RouteConsentDecisionTest {
    @Mock RideRepository rideRepository;
    @Mock RideStopRepository rideStopRepository;
    @Mock RideBookingRepository rideBookingRepository;
    @Mock RideRequestRepository rideRequestRepository;
    @Mock RouteChangeProposalRepository proposalRepository;
    @Mock RouteChangeProposalStopRepository proposalStopRepository;
    @Mock PassengerConsentRepository consentRepository;
    @Mock RouteInsertionService routeInsertionService;
    @Mock RideLifecycleEvents lifecycleEvents;
    @org.mockito.Mock com.cabride.ride_service.Pricing.RideFareLedger fareLedger;
    @InjectMocks RouteChangeProposalServiceImpl service;

    final UUID rideId = UUID.randomUUID(), proposalId = UUID.randomUUID();
    final Ride ride = Ride.builder().id(rideId).status(RideStatus.ACCEPTED).routeVersion(0L).build();
    final RideBooking newcomer = booking(BookingStatus.PENDING_APPROVAL);
    final RideBooking a = booking(BookingStatus.CONFIRMED), b = booking(BookingStatus.CONFIRMED);
    final CreateRouteChangeRequest request = new CreateRouteChangeRequest();
    final List<PassengerConsent> consents = new ArrayList<>();
    final List<RouteChangeProposalStop> snapshots = new ArrayList<>();
    final List<RideStop> active = new ArrayList<>();

    RideBooking booking(BookingStatus status) {
        return RideBooking.builder().id(UUID.randomUUID()).rideId(rideId)
                .passengerId(UUID.randomUUID()).rideRequestId(UUID.randomUUID()).status(status).build();
    }
    RideStop stop(RideBooking booking, StopType type, boolean existing, int seq) {
        return RideStop.builder().id(existing ? UUID.randomUUID() : null).rideId(rideId)
                .bookingId(booking.getId()).stopType(type).status(StopStatus.PENDING)
                .latitude(26.5).longitude(80.25).sequence(seq).build();
    }
    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service, "consentExpiryMinutes", 5L);
        request.setRideId(rideId); request.setBookingId(newcomer.getId());
        request.setPickupLatitude(26.5); request.setPickupLongitude(80.25);
        request.setDropLatitude(26.49); request.setDropLongitude(80.27);
        when(rideRepository.findByIdForUpdate(rideId)).thenReturn(Optional.of(ride));
        when(rideBookingRepository.findById(newcomer.getId())).thenReturn(Optional.of(newcomer));
        when(proposalRepository.findByRideIdAndStatusIn(eq(rideId), anyList())).thenReturn(List.of());
        active.addAll(List.of(stop(a, StopType.PICKUP,true,1), stop(b,StopType.PICKUP,true,2),
                stop(a,StopType.DROP,true,3), stop(b,StopType.DROP,true,4)));
    }
    PassengerDetourResult impact(RideBooking booking, double delay) {
        return new PassengerDetourResult(booking.getId(),0,0,0,300,300+delay,delay,delay);
    }
    void feasible(double delayA, double delayB) {
        List<RideStop> proposed = List.of(active.get(0),active.get(1),stop(newcomer,StopType.PICKUP,false,3),
                stop(newcomer,StopType.DROP,false,4),active.get(2),active.get(3));
        when(routeInsertionService.evaluateInsertion(any())).thenReturn(new RouteInsertionResult(true,"OK",
                0,Math.max(delayA,delayB),proposed,2,3,30,List.of(impact(a,delayA),impact(b,delayB))));
        when(proposalRepository.save(any())).thenAnswer(inv -> { RouteChangeProposal p=inv.getArgument(0); p.setId(proposalId); return p; });
        when(consentRepository.findByProposalId(proposalId)).thenAnswer(inv -> List.copyOf(consents));
        when(consentRepository.countByProposalIdAndStatus(proposalId,PassengerConsentStatus.PENDING)).thenAnswer(inv -> (long)consents.size());
        if (delayA>0) when(rideBookingRepository.findById(a.getId())).thenReturn(Optional.of(a));
        if (delayB>0) when(rideBookingRepository.findById(b.getId())).thenReturn(Optional.of(b));
        if (delayA>0 || delayB>0) when(consentRepository.save(any())).thenAnswer(inv -> { PassengerConsent c=inv.getArgument(0); consents.add(c); return c; });
    }
    @Test void zeroDelayActivatesImmediately() {
        feasible(0,0);
        when(proposalStopRepository.saveAll(anyList())).thenAnswer(inv -> { snapshots.addAll(inv.getArgument(0)); return snapshots; });
        when(proposalStopRepository.findByProposalIdOrderBySequenceAsc(proposalId)).thenAnswer(inv -> snapshots);
        when(rideStopRepository.findByRideIdOrderBySequenceAsc(rideId)).thenReturn(active);
        RideRequest rr = new RideRequest(); rr.setStatus(RideRequestStatus.REQUESTED); rr.setPassengerId(newcomer.getPassengerId());
        when(rideRequestRepository.findById(newcomer.getRideRequestId())).thenReturn(Optional.of(rr));
        var response=service.createProposal(request,newcomer.getPassengerId());
        assertEquals(RouteChangeProposalStatus.APPROVED,response.status());
        assertEquals(1L,ride.getRouteVersion());
        assertEquals(BookingStatus.CONFIRMED,newcomer.getStatus());
        assertEquals(RideRequestStatus.MATCHED,rr.getStatus());
        verify(consentRepository,never()).save(any());
        verify(rideStopRepository).saveAll(argThat(stops -> { int n=0; for (RideStop ignored:stops) n++; return n==6; }));
    }
    @Test void onlyDelayedPassengerMustConsent() {
        feasible(60,0);
        var response=service.createProposal(request,newcomer.getPassengerId());
        assertEquals(RouteChangeProposalStatus.PENDING,response.status());
        assertEquals(1,consents.size());
        assertEquals(a.getPassengerId(),consents.get(0).getPassengerId());
        assertEquals(PassengerConsentStatus.PENDING,consents.get(0).getStatus());
        verify(lifecycleEvents).proposal(eq(Type.CONSENT_REQUESTED),eq(ride),any(),eq(Set.of(a.getPassengerId())),eq(false));
        verifyNoInteractions(rideStopRepository);
        verify(rideRepository,never()).save(any());
        assertEquals(0L,ride.getRouteVersion());
        assertEquals(BookingStatus.PENDING_APPROVAL,newcomer.getStatus());
    }
    @Test void bothDelayedPassengersMustConsent() {
        feasible(60,30);
        assertEquals(RouteChangeProposalStatus.PENDING,service.createProposal(request,newcomer.getPassengerId()).status());
        assertEquals(2,consents.size());
        assertEquals(Set.of(a.getPassengerId(),b.getPassengerId()),Set.of(consents.get(0).getPassengerId(),consents.get(1).getPassengerId()));
        verifyNoInteractions(rideStopRepository);
        verify(rideRepository,never()).save(any());
    }
    @Test void infeasibleInsertionDoesNotCreateProposal() {
        when(routeInsertionService.evaluateInsertion(any())).thenReturn(new RouteInsertionResult(false,"Excessive detour",0,0,List.of(),-1,-1));
        assertEquals("Excessive detour",assertThrows(IllegalStateException.class,()->service.createProposal(request,newcomer.getPassengerId())).getMessage());
        verify(proposalRepository,never()).save(any());
        verifyNoInteractions(proposalStopRepository,consentRepository,rideStopRepository,lifecycleEvents);
    }
}
