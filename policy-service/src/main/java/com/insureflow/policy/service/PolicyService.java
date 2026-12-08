package com.insureflow.policy.service;

import com.insureflow.common.dto.PolicyVerificationResponse;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.policy.domain.PolicyEntity;
import com.insureflow.policy.domain.PolicyStatus;
import com.insureflow.policy.dto.PolicyDtos.CreatePolicyRequest;
import com.insureflow.policy.dto.PolicyDtos.PolicyResponse;
import com.insureflow.policy.dto.PolicyDtos.PremiumCalculationRequest;
import com.insureflow.policy.dto.PolicyDtos.PremiumQuoteResponse;
import com.insureflow.policy.dto.PolicyDtos.UpdatePolicyRequest;
import com.insureflow.policy.repository.PolicyRepository;
import com.insureflow.policy.web.PolicyExceptionHandler.PolicyNotFoundException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class PolicyService {

    private static final Logger log = LoggerFactory.getLogger(PolicyService.class);

    private final PolicyRepository policyRepository;
    private final PremiumCalculator premiumCalculator;
    private final Counter policiesCreatedCounter;

    public PolicyService(
            PolicyRepository policyRepository,
            PremiumCalculator premiumCalculator,
            MeterRegistry meterRegistry
    ) {
        this.policyRepository = policyRepository;
        this.premiumCalculator = premiumCalculator;
        this.policiesCreatedCounter = Counter.builder("insureflow.policies.created")
                .description("Total number of policies created")
                .register(meterRegistry);
    }

    @Transactional
    public PolicyResponse createPolicy(CreatePolicyRequest request, UserPrincipal caller) {
        if (caller.role() == Role.ADJUSTER) {
            throw new AccessDeniedException("Adjusters cannot originate policies");
        }

        Long targetCustomerId = caller.isAdmin() && request.customerId() != null
                ? request.customerId()
                : caller.userId();
        String targetEmail = caller.isAdmin() && request.customerEmail() != null && !request.customerEmail().isBlank()
                ? request.customerEmail().trim()
                : caller.email();

        LocalDate startDate = request.startDate() != null ? request.startDate() : LocalDate.now();
        LocalDate endDate = request.endDate() != null ? request.endDate() : startDate.plusYears(1);
        if (!endDate.isAfter(startDate)) {
            throw new IllegalArgumentException("Policy endDate must be after startDate");
        }

        PremiumQuoteResponse quote = premiumCalculator.calculate(new PremiumCalculationRequest(
                request.policyType(),
                request.coverageAmount(),
                request.deductible(),
                request.holderAge(),
                request.riskTier()
        ));

        PolicyEntity entity = new PolicyEntity();
        entity.setPolicyNumber(generatePolicyNumber());
        entity.setCustomerId(targetCustomerId);
        entity.setCustomerEmail(targetEmail);
        entity.setHolderName(request.holderName().trim());
        entity.setPolicyType(request.policyType());
        entity.setCoverageAmount(request.coverageAmount());
        entity.setDeductible(request.deductible());
        entity.setHolderAge(request.holderAge());
        entity.setRiskTier(request.riskTier());
        entity.setAnnualPremium(quote.annualPremium());
        entity.setMonthlyPremium(quote.monthlyPremium());
        entity.setStatus(PolicyStatus.ACTIVE);
        entity.setStartDate(startDate);
        entity.setEndDate(endDate);

        PolicyEntity saved = policyRepository.save(entity);
        policiesCreatedCounter.increment();
        log.info("Created policy {} for customerId={} type={} annualPremium={}",
                saved.getPolicyNumber(), saved.getCustomerId(), saved.getPolicyType(), saved.getAnnualPremium());
        return PolicyResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<PolicyResponse> listPolicies(UserPrincipal caller) {
        List<PolicyEntity> entities = caller.isStaff()
                ? policyRepository.findAllByOrderByCreatedAtDesc()
                : policyRepository.findByCustomerIdOrderByCreatedAtDesc(caller.userId());
        return entities.stream().map(PolicyResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public PolicyResponse getPolicy(Long id, UserPrincipal caller) {
        PolicyEntity entity = findPolicyOrThrow(id);
        enforceReadAccess(entity, caller);
        return PolicyResponse.from(entity);
    }

    @Transactional
    public PolicyResponse updatePolicy(Long id, UpdatePolicyRequest request, UserPrincipal caller) {
        PolicyEntity entity = findPolicyOrThrow(id);
        enforceWriteAccess(entity, caller);

        LocalDate startDate = request.startDate() != null ? request.startDate() : entity.getStartDate();
        LocalDate endDate = request.endDate() != null ? request.endDate() : entity.getEndDate();
        if (!endDate.isAfter(startDate)) {
            throw new IllegalArgumentException("Policy endDate must be after startDate");
        }

        PremiumQuoteResponse quote = premiumCalculator.calculate(new PremiumCalculationRequest(
                request.policyType(),
                request.coverageAmount(),
                request.deductible(),
                request.holderAge(),
                request.riskTier()
        ));

        entity.setHolderName(request.holderName().trim());
        entity.setPolicyType(request.policyType());
        entity.setCoverageAmount(request.coverageAmount());
        entity.setDeductible(request.deductible());
        entity.setHolderAge(request.holderAge());
        entity.setRiskTier(request.riskTier());
        entity.setAnnualPremium(quote.annualPremium());
        entity.setMonthlyPremium(quote.monthlyPremium());
        entity.setStartDate(startDate);
        entity.setEndDate(endDate);
        if (request.status() != null && caller.isAdmin()) {
            entity.setStatus(request.status());
        }

        PolicyEntity saved = policyRepository.save(entity);
        log.info("Updated policy {} annualPremium={}", saved.getPolicyNumber(), saved.getAnnualPremium());
        return PolicyResponse.from(saved);
    }

    @Transactional
    public PolicyResponse cancelPolicy(Long id, UserPrincipal caller) {
        PolicyEntity entity = findPolicyOrThrow(id);
        enforceWriteAccess(entity, caller);
        entity.setStatus(PolicyStatus.CANCELLED);
        PolicyEntity saved = policyRepository.save(entity);
        log.info("Cancelled policy {} by userId={}", saved.getPolicyNumber(), caller.userId());
        return PolicyResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PolicyVerificationResponse verifyPolicy(Long id, BigDecimal claimAmount, UserPrincipal caller) {
        PolicyEntity entity = policyRepository.findById(id).orElse(null);
        if (entity == null) {
            return new PolicyVerificationResponse(
                    false, id, null, null, null, null, "NOT_FOUND", "Policy not found");
        }
        if (caller.role() == Role.CUSTOMER && !entity.getCustomerId().equals(caller.userId())) {
            return new PolicyVerificationResponse(
                    false, entity.getId(), entity.getPolicyNumber(), entity.getCustomerId(),
                    entity.getCustomerEmail(), entity.getCoverageAmount(), entity.getStatus().name(),
                    "Policy belongs to another customer");
        }
        if (entity.getStatus() != PolicyStatus.ACTIVE) {
            return new PolicyVerificationResponse(
                    false, entity.getId(), entity.getPolicyNumber(), entity.getCustomerId(),
                    entity.getCustomerEmail(), entity.getCoverageAmount(), entity.getStatus().name(),
                    "Policy is not active");
        }
        LocalDate today = LocalDate.now();
        if (today.isBefore(entity.getStartDate()) || today.isAfter(entity.getEndDate())) {
            return new PolicyVerificationResponse(
                    false, entity.getId(), entity.getPolicyNumber(), entity.getCustomerId(),
                    entity.getCustomerEmail(), entity.getCoverageAmount(), entity.getStatus().name(),
                    "Policy is outside coverage effective dates");
        }
        if (claimAmount != null && claimAmount.compareTo(entity.getCoverageAmount()) > 0) {
            return new PolicyVerificationResponse(
                    false, entity.getId(), entity.getPolicyNumber(), entity.getCustomerId(),
                    entity.getCustomerEmail(), entity.getCoverageAmount(), entity.getStatus().name(),
                    "Claim amount exceeds policy coverage limit");
        }
        return new PolicyVerificationResponse(
                true, entity.getId(), entity.getPolicyNumber(), entity.getCustomerId(),
                entity.getCustomerEmail(), entity.getCoverageAmount(), entity.getStatus().name(),
                "VERIFIED");
    }

    private PolicyEntity findPolicyOrThrow(Long id) {
        return policyRepository.findById(id)
                .orElseThrow(() -> new PolicyNotFoundException("Policy " + id + " not found"));
    }

    private void enforceReadAccess(PolicyEntity entity, UserPrincipal caller) {
        if (!caller.isStaff() && !entity.getCustomerId().equals(caller.userId())) {
            throw new AccessDeniedException("Customers can only view their own policies");
        }
    }

    private void enforceWriteAccess(PolicyEntity entity, UserPrincipal caller) {
        if (caller.isAdmin()) {
            return;
        }
        if (caller.role() == Role.CUSTOMER && entity.getCustomerId().equals(caller.userId())) {
            return;
        }
        throw new AccessDeniedException("You do not have permission to modify this policy");
    }

    private String generatePolicyNumber() {
        String candidate;
        do {
            String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            candidate = "POL-" + LocalDate.now().getYear() + "-" + suffix;
        } while (policyRepository.existsByPolicyNumber(candidate));
        return candidate;
    }
}
