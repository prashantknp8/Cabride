package com.cabride.ride_service.Service.Impl;

import com.cabride.ride_service.Client.DriverClient;
import com.cabride.ride_service.Dto.Response.DriverResponse;
import com.cabride.ride_service.Entity.Ride;
import com.cabride.ride_service.Entity.RideBooking;
import com.cabride.ride_service.Entity.RideRequest;
import com.cabride.ride_service.Enums.RideRequestStatus;
import com.cabride.ride_service.Exception.ResourceNotFoundException;
import com.cabride.ride_service.Repository.RideBookingRepository;
import com.cabride.ride_service.Repository.RideRepository;
import com.cabride.ride_service.Repository.RideRequestRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class RideRequestServiceImplTest {

    @Mock
    private RideRequestRepository rideRequestRepository;

    @Mock
    private RideRepository rideRepository;

    @Mock
    private RideBookingRepository rideBookingRepository;

    @Mock
    private DriverClient driverClient;

    @Mock private com.cabride.ride_service.Service.RideLifecycleEvents lifecycleEvents;
    @Mock private com.cabride.ride_service.Service.RideStopService rideStopService;
    @Mock private com.cabride.ride_service.Service.RouteChangeProposalService routeChangeProposalService;
    @InjectMocks
    private RideRequestServiceImpl rideRequestService;

    @Test
    void ongoingBookingWithZeroUnreservedSeatsDefersReservationToActivation() {
        UUID rideId = UUID.randomUUID(), requestId = UUID.randomUUID(), passengerId = UUID.randomUUID();
        Ride ride = Ride.builder().id(rideId).rideType(com.cabride.ride_service.Enums.RideType.SHARED)
                .status(com.cabride.ride_service.Enums.RideStatus.IN_PROGRESS).availableSeats(0).build();
        RideRequest request = RideRequest.builder().id(requestId).passengerId(passengerId)
                .rideType(com.cabride.ride_service.Enums.RideType.SHARED).build();
        when(rideRepository.findByIdForUpdate(rideId)).thenReturn(Optional.of(ride));
        when(rideRequestRepository.findByIdAndPassengerIdAndStatus(requestId, passengerId, RideRequestStatus.REQUESTED))
                .thenReturn(Optional.of(request));
        when(rideBookingRepository.save(any(RideBooking.class))).thenAnswer(invocation -> {
            RideBooking booking = invocation.getArgument(0);
            assertEquals(Boolean.TRUE, booking.getDeferredSeatReservation());
            assertEquals(com.cabride.ride_service.Enums.BookingStatus.PENDING_APPROVAL, booking.getStatus());
            booking.setId(UUID.randomUUID());
            return booking;
        });
        rideRequestService.bookSharedRide(requestId, rideId, passengerId);
        assertEquals(0, ride.getAvailableSeats());
        verify(rideRepository, never()).save(any(Ride.class));
        verify(routeChangeProposalService).createProposal(any(), eq(passengerId));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(com.cabride.ride_service.Enums.RideType.class)
    void confirmRequest_shouldCreateRideAndBooking(com.cabride.ride_service.Enums.RideType rideType){
        //Arrange
        UUID requestId=UUID.randomUUID();
        UUID passengerId=UUID.randomUUID();
        UUID driverId=UUID.randomUUID();
        String token="test-token";

        RideRequest request=RideRequest.builder()
                .id(requestId)
                .rideType(rideType)
                .passengerId(passengerId)
                .pickupLat(26.55)
                .pickupLon(80.45)
                .destinationLat(26.50)
                .destinationLon(90.43)
                .status(RideRequestStatus.DRIVER_ACCEPTED)
                .acceptedDriverId(driverId)
                .build();

        DriverResponse driver=new DriverResponse();
        driver.setVehicleCapacity(4);

        when(rideRequestRepository.findByIdAndPassengerIdAndStatus(
                requestId,
                passengerId,
                RideRequestStatus.DRIVER_ACCEPTED
        )).thenReturn(Optional.of(request));

        when(rideBookingRepository.existsByRideRequestId(requestId))
                .thenReturn(false);

        when(driverClient.getDriverById(driverId,token)).thenReturn(driver);

        when(rideRepository.save(any(Ride.class)))
                .thenAnswer(invocation -> {
                    Ride ride=invocation.getArgument(0);
                    ride.setId(UUID.randomUUID());
                    return ride;
                });

        when(rideBookingRepository.save(any(RideBooking.class))).thenAnswer(invocation -> {
            RideBooking booking = invocation.getArgument(0);
            booking.setId(UUID.randomUUID());
            return booking;
        });

        //Act
        rideRequestService.confirmRequest(requestId,passengerId,token);

        //Assert
        verify(rideRepository).save(argThat(ride -> ride.getRideType() == rideType));
        verify(rideStopService).createStops(any(UUID.class), any(UUID.class), eq(26.55), eq(80.45), eq(26.50), eq(90.43));
        verify(rideBookingRepository).save(any(RideBooking.class));
        assertEquals(RideRequestStatus.MATCHED,request.getStatus());
    }
    @Test
    void confirmRequest_shouldRejectInvalidRequest(){
        //Arrange
        UUID requestId=UUID.randomUUID();
        UUID passengerId=UUID.randomUUID();
        UUID driverId=UUID.randomUUID();
        String token="test-token";

        when(rideRequestRepository.findByIdAndPassengerIdAndStatus(
                requestId,
                passengerId,
                RideRequestStatus.DRIVER_ACCEPTED
        )).thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                ()->rideRequestService.confirmRequest(
                        requestId,passengerId,token
                )
        );
        verify(rideRepository,never()).save(any(Ride.class));
        verify(rideBookingRepository, never()).save(any(RideBooking.class));

    }

    @Test
    void confirmRequest_shouldRejectInvalidVehicleCapacity() {
        UUID requestId = UUID.randomUUID();
        UUID passengerId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        String token = "test-token";

        RideRequest request = RideRequest.builder()
                .id(requestId)
                .passengerId(passengerId)
                .status(RideRequestStatus.DRIVER_ACCEPTED)
                .acceptedDriverId(driverId)
                .build();

        DriverResponse driver = new DriverResponse();
        driver.setVehicleCapacity(0);

        when(rideRequestRepository
                .findByIdAndPassengerIdAndStatus(
                        requestId,
                        passengerId,
                        RideRequestStatus.DRIVER_ACCEPTED))
                .thenReturn(Optional.of(request));

        when(rideBookingRepository.existsByRideRequestId(requestId))
                .thenReturn(false);

        when(driverClient.getDriverById(driverId, token))
                .thenReturn(driver);

        assertThrows(
                IllegalStateException.class,
                () -> rideRequestService.confirmRequest(
                        requestId, passengerId, token)
        );

        verify(rideRepository, never()).save(any(Ride.class));
        verify(rideBookingRepository, never()).save(any(RideBooking.class));
    }



    @Test
    void acceptRejectsDriverWithActiveRideEvenWhenAvailable() {
        UUID requestId = UUID.randomUUID(), driverId = UUID.randomUUID();
        DriverResponse driver = new DriverResponse();
        driver.setId(driverId);
        driver.setStatus("AVAILABLE");
        when(rideRequestRepository.findByIdAndStatus(requestId, RideRequestStatus.REQUESTED))
                .thenReturn(Optional.of(RideRequest.builder().id(requestId).build()));
        when(driverClient.getMyDriverProfile("token")).thenReturn(driver);
        when(rideRepository.existsByDriverIdAndStatusIn(eq(driverId), anyList())).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> rideRequestService.acceptRequest(requestId, "token"));
        var order = inOrder(rideRequestRepository, rideRepository);
        order.verify(rideRequestRepository).lockDriverAssignment(driverId.toString());
        order.verify(rideRepository).existsByDriverIdAndStatusIn(eq(driverId), anyList());
        verify(driverClient, never()).reserveDriver(any(), any());
        verify(rideRequestRepository, never()).save(any());
    }

    @Test
    void confirmRejectsDriverWithActiveRide() {
        UUID requestId = UUID.randomUUID(), passengerId = UUID.randomUUID(), driverId = UUID.randomUUID();
        when(rideRequestRepository.findByIdAndPassengerIdAndStatus(requestId, passengerId, RideRequestStatus.DRIVER_ACCEPTED))
                .thenReturn(Optional.of(RideRequest.builder().id(requestId).acceptedDriverId(driverId).build()));
        when(rideRepository.existsByDriverIdAndStatusIn(eq(driverId), anyList())).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> rideRequestService.confirmRequest(requestId, passengerId, "token"));
        var order = inOrder(rideRequestRepository, rideRepository);
        order.verify(rideRequestRepository).lockDriverAssignment(driverId.toString());
        order.verify(rideRepository).existsByDriverIdAndStatusIn(eq(driverId), anyList());
        verify(rideRepository, never()).save(any());
        verify(rideBookingRepository, never()).save(any());
    }
}
