package com.cabride.ride_service.Service;

import com.cabride.ride_service.Dto.Request.CreateRouteChangeRequest;
import com.cabride.ride_service.Dto.Response.RouteChangeProposalResponse;

import java.util.UUID;

public interface RouteChangeProposalService {

    RouteChangeProposalResponse createProposal(
            CreateRouteChangeRequest request,
            UUID requestingPassengerId
    );

    RouteChangeProposalResponse submitConsent(
            UUID proposalId,
            UUID passengerId,
            boolean approved
    );

    RouteChangeProposalResponse cancelProposal(UUID proposalId, UUID passengerId);

    void expireProposal(UUID rideId, UUID proposalId);

    RouteChangeProposalResponse getProposal(UUID proposalId);
}