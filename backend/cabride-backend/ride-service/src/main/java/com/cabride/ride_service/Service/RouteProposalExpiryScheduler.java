package com.cabride.ride_service.Service;

import com.cabride.ride_service.Entity.RouteChangeProposal;
import com.cabride.ride_service.Enums.RouteChangeProposalStatus;
import com.cabride.ride_service.Repository.RouteChangeProposalRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
public class RouteProposalExpiryScheduler {

    private final RouteChangeProposalRepository proposalRepository;
    private final RouteChangeProposalService proposalService;

    /**
     * Expires proposals that have passed their consent deadline.
     * The active ride route remains untouched.
     */
    @Scheduled(fixedDelayString = "${cabride.route-consent.expiry-check-ms:60000}")
    public void expirePendingProposals() {

        List<RouteChangeProposal> expiredProposals =
                proposalRepository.findByStatusAndExpiresAtBefore(
                        RouteChangeProposalStatus.PENDING,
                        LocalDateTime.now()
                );

        for (RouteChangeProposal proposal : expiredProposals) {
            try { proposalService.expireProposal(proposal.getRideId(), proposal.getId()); }
            catch (RuntimeException ex) { log.warn("Proposal expiry failed: {}", proposal.getId(), ex); }
        }


    }
}