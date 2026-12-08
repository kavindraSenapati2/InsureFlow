package com.insureflow.claims.service;

import com.insureflow.claims.domain.ClaimEntity;
import com.insureflow.claims.domain.ClaimStatus;
import com.insureflow.claims.dto.ClaimDtos.CreateClaimRequest;
import com.insureflow.claims.dto.ClaimDtos.UpdateClaimStatusRequest;
import com.insureflow.claims.repository.ClaimRepository;
import com.insureflow.claims.repository.ClaimStatusHistoryRepository;
import com.insureflow.claims.web.ClaimsExceptionHandler.InvalidStatusTransitionException;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClaimServiceUnitTest {

    @Mock
    private ClaimRepository claimRepository;
    @Mock
    private ClaimStatusHistoryRepository historyRepository;
    @Mock
    private PolicyVerificationClient policyVerificationClient;
    @Mock
    private ClaimEventPublisher eventPublisher;

    private ClaimService claimService;

    @BeforeEach
    void setUp() {
        claimService = new ClaimService(
                claimRepository,
                historyRepository,
                policyVerificationClient,
                eventPublisher,
                new SimpleMeterRegistry()
        );
    }

    @Test
    void workflowStateMachineAllowsOnlyValidTransitions() {
        assertThat(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.UNDER_REVIEW)).isTrue();
        assertThat(ClaimStatus.SUBMITTED.canTransitionTo(ClaimStatus.APPROVED)).isFalse();
        assertThat(ClaimStatus.UNDER_REVIEW.canTransitionTo(ClaimStatus.APPROVED)).isTrue();
        assertThat(ClaimStatus.UNDER_REVIEW.canTransitionTo(ClaimStatus.REJECTED)).isTrue();
        assertThat(ClaimStatus.APPROVED.canTransitionTo(ClaimStatus.REJECTED)).isFalse();
        assertThat(ClaimStatus.REJECTED.canTransitionTo(ClaimStatus.UNDER_REVIEW)).isFalse();
    }

    @Test
    void adjusterCannotSubmitCustomerClaim() {
        UserPrincipal adjuster = new UserPrincipal(2L, "adj1", "adj1@insureflow.io", Role.ADJUSTER);
        CreateClaimRequest request = new CreateClaimRequest(
                10L, LocalDate.now().minusDays(1), new BigDecimal("1200.00"), "Rear bumper damage at intersection");

        assertThatThrownBy(() -> claimService.submitClaim(request, adjuster, "jwt"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void customerCannotTransitionClaimStatus() {
        UserPrincipal customer = new UserPrincipal(3L, "cust1", "cust1@insureflow.io", Role.CUSTOMER);
        UpdateClaimStatusRequest req = new UpdateClaimStatusRequest(ClaimStatus.UNDER_REVIEW, "Self approve");

        assertThatThrownBy(() -> claimService.updateStatus(1L, req, customer))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsDirectJumpFromSubmittedToApproved() {
        ClaimEntity entity = new ClaimEntity();
        entity.setId(5L);
        entity.setClaimNumber("CLM-2026-TEST");
        entity.setCustomerId(3L);
        entity.setStatus(ClaimStatus.SUBMITTED);
        when(claimRepository.findById(5L)).thenReturn(Optional.of(entity));

        UserPrincipal adjuster = new UserPrincipal(2L, "adj1", "adj1@insureflow.io", Role.ADJUSTER);
        UpdateClaimStatusRequest req = new UpdateClaimStatusRequest(ClaimStatus.APPROVED, "Skipping review");

        assertThatThrownBy(() -> claimService.updateStatus(5L, req, adjuster))
                .isInstanceOf(InvalidStatusTransitionException.class);
    }

    @Test
    void customerCannotReadAnotherCustomersClaim() {
        ClaimEntity entity = new ClaimEntity();
        entity.setId(9L);
        entity.setCustomerId(3L);
        when(claimRepository.findById(9L)).thenReturn(Optional.of(entity));

        UserPrincipal otherCustomer = new UserPrincipal(4L, "cust2", "cust2@insureflow.io", Role.CUSTOMER);

        assertThatThrownBy(() -> claimService.getClaim(9L, otherCustomer))
                .isInstanceOf(AccessDeniedException.class);
    }
}
