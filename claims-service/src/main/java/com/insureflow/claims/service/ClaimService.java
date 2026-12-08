package com.insureflow.claims.service;

import com.insureflow.claims.domain.ClaimEntity;
import com.insureflow.claims.domain.ClaimStatus;
import com.insureflow.claims.domain.ClaimStatusHistoryEntity;
import com.insureflow.claims.dto.ClaimDtos.ClaimResponse;
import com.insureflow.claims.dto.ClaimDtos.CreateClaimRequest;
import com.insureflow.claims.dto.ClaimDtos.UpdateClaimStatusRequest;
import com.insureflow.claims.repository.ClaimRepository;
import com.insureflow.claims.repository.ClaimStatusHistoryRepository;
import com.insureflow.claims.service.PolicyVerificationClient.VerificationOutcome;
import com.insureflow.claims.web.ClaimsExceptionHandler.ClaimNotFoundException;
import com.insureflow.claims.web.ClaimsExceptionHandler.InvalidStatusTransitionException;
import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.events.ClaimStatusChangedEvent;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.common.web.InsureFlowHeaders;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class ClaimService {

    private static final Logger log = LoggerFactory.getLogger(ClaimService.class);

    private final ClaimRepository claimRepository;
    private final ClaimStatusHistoryRepository historyRepository;
    private final PolicyVerificationClient policyVerificationClient;
    private final ClaimEventPublisher eventPublisher;
    private final Counter claimsSubmittedCounter;
    private final Counter claimsReviewedCounter;

    public ClaimService(
            ClaimRepository claimRepository,
            ClaimStatusHistoryRepository historyRepository,
            PolicyVerificationClient policyVerificationClient,
            ClaimEventPublisher eventPublisher,
            MeterRegistry meterRegistry
    ) {
        this.claimRepository = claimRepository;
        this.historyRepository = historyRepository;
        this.policyVerificationClient = policyVerificationClient;
        this.eventPublisher = eventPublisher;
        this.claimsSubmittedCounter = Counter.builder("insureflow.claims.submitted")
                .description("Total number of claims submitted")
                .register(meterRegistry);
        this.claimsReviewedCounter = Counter.builder("insureflow.claims.status_transitions")
                .description("Total number of claim status transitions")
                .register(meterRegistry);
    }

    @Transactional
    public ClaimResponse submitClaim(CreateClaimRequest request, UserPrincipal caller, String rawToken) {
        if (caller.role() == Role.ADJUSTER) {
            throw new AccessDeniedException("Adjusters cannot file customer claims");
        }

        VerificationOutcome verification = policyVerificationClient.verify(
                request.policyId(), request.claimAmount(), rawToken);

        ClaimEntity entity = new ClaimEntity();
        entity.setClaimNumber(generateClaimNumber());
        entity.setPolicyId(request.policyId());
        entity.setPolicyNumber(verification.policyNumber());
        entity.setCustomerId(caller.userId());
        entity.setCustomerEmail(caller.email());
        entity.setIncidentDate(request.incidentDate());
        entity.setClaimAmount(request.claimAmount());
        entity.setDescription(request.description().trim());
        entity.setStatus(ClaimStatus.SUBMITTED);
        entity.setPolicyVerified(verification.verified());
        entity.setVerificationNote(verification.note());

        ClaimEntity saved = claimRepository.save(entity);
        ClaimStatusHistoryEntity initialHistory = recordHistory(
                saved.getId(), null, ClaimStatus.SUBMITTED, caller.userId(),
                "Claim submitted (" + verification.note() + ")");

        String correlationId = currentCorrelationId();
        eventPublisher.publishClaimCreated(new ClaimCreatedEvent(
                UUID.randomUUID(),
                saved.getId(),
                saved.getClaimNumber(),
                saved.getPolicyId(),
                saved.getPolicyNumber(),
                saved.getCustomerId(),
                saved.getCustomerEmail(),
                saved.getClaimAmount(),
                saved.getDescription(),
                saved.getStatus().name(),
                saved.isPolicyVerified(),
                correlationId,
                Instant.now()
        ));

        claimsSubmittedCounter.increment();
        log.info("Submitted claim {} for policyId={} verified={}",
                saved.getClaimNumber(), saved.getPolicyId(), saved.isPolicyVerified());
        return ClaimResponse.from(saved, List.of(initialHistory));
    }

    @Transactional(readOnly = true)
    public List<ClaimResponse> listClaims(ClaimStatus statusFilter, UserPrincipal caller) {
        List<ClaimEntity> entities;
        if (caller.isStaff()) {
            entities = statusFilter != null
                    ? claimRepository.findByStatusOrderByCreatedAtDesc(statusFilter)
                    : claimRepository.findAllByOrderByCreatedAtDesc();
        } else {
            entities = statusFilter != null
                    ? claimRepository.findByCustomerIdAndStatusOrderByCreatedAtDesc(caller.userId(), statusFilter)
                    : claimRepository.findByCustomerIdOrderByCreatedAtDesc(caller.userId());
        }
        return entities.stream()
                .map(c -> ClaimResponse.from(c, historyRepository.findByClaimIdOrderByChangedAtAsc(c.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ClaimResponse getClaim(Long id, UserPrincipal caller) {
        ClaimEntity entity = findClaimOrThrow(id);
        if (!caller.isStaff() && !entity.getCustomerId().equals(caller.userId())) {
            throw new AccessDeniedException("Customers can only view their own claims");
        }
        return ClaimResponse.from(entity, historyRepository.findByClaimIdOrderByChangedAtAsc(entity.getId()));
    }

    @Transactional
    public ClaimResponse updateStatus(Long id, UpdateClaimStatusRequest request, UserPrincipal caller) {
        if (!caller.isStaff()) {
            throw new AccessDeniedException("Only adjusters or admins can transition claim status");
        }

        ClaimEntity entity = findClaimOrThrow(id);
        ClaimStatus previous = entity.getStatus();
        ClaimStatus target = request.status();
        if (!previous.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(
                    "Invalid status transition from " + previous + " to " + target);
        }

        entity.setStatus(target);
        entity.setReviewerId(caller.userId());
        if (request.reviewNotes() != null && !request.reviewNotes().isBlank()) {
            entity.setReviewNotes(request.reviewNotes().trim());
        }

        ClaimEntity saved = claimRepository.save(entity);
        recordHistory(saved.getId(), previous, target, caller.userId(), saved.getReviewNotes());

        String correlationId = currentCorrelationId();
        eventPublisher.publishClaimStatusChanged(new ClaimStatusChangedEvent(
                UUID.randomUUID(),
                saved.getId(),
                saved.getClaimNumber(),
                saved.getPolicyId(),
                saved.getCustomerId(),
                saved.getCustomerEmail(),
                previous.name(),
                target.name(),
                caller.userId(),
                saved.getReviewNotes(),
                correlationId,
                Instant.now()
        ));

        claimsReviewedCounter.increment();
        log.info("Updated claim {} status {}->{} by reviewerId={}",
                saved.getClaimNumber(), previous, target, caller.userId());
        return ClaimResponse.from(saved, historyRepository.findByClaimIdOrderByChangedAtAsc(saved.getId()));
    }

    private ClaimEntity findClaimOrThrow(Long id) {
        return claimRepository.findById(id)
                .orElseThrow(() -> new ClaimNotFoundException("Claim " + id + " not found"));
    }

    private ClaimStatusHistoryEntity recordHistory(
            Long claimId,
            ClaimStatus fromStatus,
            ClaimStatus toStatus,
            Long changedBy,
            String notes
    ) {
        ClaimStatusHistoryEntity entry = new ClaimStatusHistoryEntity();
        entry.setClaimId(claimId);
        entry.setFromStatus(fromStatus);
        entry.setToStatus(toStatus);
        entry.setChangedBy(changedBy);
        entry.setNotes(notes);
        return historyRepository.save(entry);
    }

    private String currentCorrelationId() {
        String corr = MDC.get(InsureFlowHeaders.MDC_CORRELATION_ID);
        return corr != null && !corr.isBlank() ? corr : UUID.randomUUID().toString();
    }

    private String generateClaimNumber() {
        String candidate;
        do {
            String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            candidate = "CLM-" + LocalDate.now().getYear() + "-" + suffix;
        } while (claimRepository.existsByClaimNumber(candidate));
        return candidate;
    }
}
