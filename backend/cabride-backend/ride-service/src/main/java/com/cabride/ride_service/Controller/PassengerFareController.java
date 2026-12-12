package com.cabride.ride_service.Controller;

import com.cabride.ride_service.Pricing.PassengerFareService;
import com.cabride.ride_service.Service.RideAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('CUSTOMER')")
public class PassengerFareController {
    private final RideAccessService access;
    private final PassengerFareService fares;
    @GetMapping("/api/rides/{rideId}/bookings/{bookingId}/fare")
    public PassengerFareService.Fare fare(@PathVariable UUID rideId,@PathVariable UUID bookingId,Authentication auth,@RequestHeader("Authorization") String token) {
        return fares.fare(access.requireMember(rideId,auth,token),bookingId,UUID.fromString(auth.getName()));
    }
    @GetMapping("/api/route-change-proposals/{proposalId}/fare-preview")
    public List<PassengerFareService.Preview> preview(@PathVariable UUID proposalId,Authentication auth,@RequestHeader("Authorization") String token) {
        var proposal=access.requireProposal(proposalId,auth,token);
        return fares.preview(access.ride(proposal.getRideId()),proposal,UUID.fromString(auth.getName()));
    }
}
