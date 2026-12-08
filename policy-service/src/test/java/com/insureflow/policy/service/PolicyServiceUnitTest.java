package com.insureflow.policy.service;

import com.insureflow.common.dto.PolicyVerificationResponse;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.policy.domain.PolicyEntity;
import com.insureflow.policy.domain.PolicyStatus;
import com.insureflow.policy.domain.PolicyType;
import com.insureflow.policy.domain.RiskTier;
import com.insureflow.policy.dto.PolicyDtos.CreatePolicyRequest;
import com.insureflow.policy.repository.PolicyRepository;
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
class PolicyServiceUnitTest {

    @Mock
    private PolicyRepository policyRepository;

    private PolicyService policyService;

    @BeforeEach
    void setUp() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        policyService = new PolicyService(policyRepository, new PremiumCalculator(registry), registry);
    }

    @Test
    void adjusterCannotOriginatePolicies() {
        UserPrincipal adjuster = new UserPrincipal(2L, "adj", "adj@insureflow.io", Role.ADJUSTER);
        CreatePolicyRequest req = new CreatePolicyRequest(
                10L, "c@insureflow.io", "Customer", PolicyType.AUTO,
                new BigDecimal("25000.00"), new BigDecimal("500.00"), 30, RiskTier.MEDIUM, null, null);

        assertThatThrownBy(() -> policyService.createPolicy(req, adjuster))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void verifyPolicyRejectsClaimExceedingCoverageLimit() {
        PolicyEntity policy = activePolicy(1L, 10L, new BigDecimal("20000.00"));
        when(policyRepository.findById(1L)).thenReturn(Optional.of(policy));

        UserPrincipal customer = new UserPrincipal(10L, "cust", "cust@insureflow.io", Role.CUSTOMER);
        PolicyVerificationResponse resp = policyService.verifyPolicy(1L, new BigDecimal("25000.00"), customer);

        assertThat(resp.valid()).isFalse();
        assertThat(resp.reason()).contains("coverage limit");
    }

    @Test
    void verifyPolicyRejectsCancelledPolicy() {
        PolicyEntity policy = activePolicy(1L, 10L, new BigDecimal("20000.00"));
        policy.setStatus(PolicyStatus.CANCELLED);
        when(policyRepository.findById(1L)).thenReturn(Optional.of(policy));

        UserPrincipal customer = new UserPrincipal(10L, "cust", "cust@insureflow.io", Role.CUSTOMER);
        PolicyVerificationResponse resp = policyService.verifyPolicy(1L, new BigDecimal("1000.00"), customer);

        assertThat(resp.valid()).isFalse();
        assertThat(resp.status()).isEqualTo("CANCELLED");
    }

    @Test
    void verifyPolicyApprovesValidActivePolicy() {
        PolicyEntity policy = activePolicy(1L, 10L, new BigDecimal("50000.00"));
        when(policyRepository.findById(1L)).thenReturn(Optional.of(policy));

        UserPrincipal customer = new UserPrincipal(10L, "cust", "cust@insureflow.io", Role.CUSTOMER);
        PolicyVerificationResponse resp = policyService.verifyPolicy(1L, new BigDecimal("4500.00"), customer);

        assertThat(resp.valid()).isTrue();
        assertThat(resp.policyNumber()).isEqualTo("POL-2026-TEST01");
    }

    private PolicyEntity activePolicy(Long id, Long customerId, BigDecimal coverage) {
        PolicyEntity p = new PolicyEntity();
        p.setId(id);
        p.setPolicyNumber("POL-2026-TEST01");
        p.setCustomerId(customerId);
        p.setCustomerEmail("cust@insureflow.io");
        p.setHolderName("Cust");
        p.setPolicyType(PolicyType.AUTO);
        p.setCoverageAmount(coverage);
        p.setDeductible(new BigDecimal("500.00"));
        p.setHolderAge(32);
        p.setRiskTier(RiskTier.LOW);
        p.setAnnualPremium(new BigDecimal("900.00"));
        p.setMonthlyPremium(new BigDecimal("75.00"));
        p.setStatus(PolicyStatus.ACTIVE);
        p.setStartDate(LocalDate.now().minusDays(10));
        p.setEndDate(LocalDate.now().plusDays(300));
        return p;
    }
}
