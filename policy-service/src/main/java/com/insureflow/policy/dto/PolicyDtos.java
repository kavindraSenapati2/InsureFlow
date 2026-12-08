package com.insureflow.policy.dto;

import com.insureflow.policy.domain.PolicyEntity;
import com.insureflow.policy.domain.PolicyStatus;
import com.insureflow.policy.domain.PolicyType;
import com.insureflow.policy.domain.RiskTier;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class PolicyDtos {

    private PolicyDtos() {
    }

    public record PremiumCalculationRequest(
            @NotNull(message = "Policy type is required")
            PolicyType policyType,
            @NotNull(message = "Coverage amount is required")
            @DecimalMin(value = "1000.00", message = "Coverage amount must be at least 1000.00")
            BigDecimal coverageAmount,
            @NotNull(message = "Deductible is required")
            @DecimalMin(value = "0.00", message = "Deductible cannot be negative")
            BigDecimal deductible,
            @Min(value = 18, message = "Holder age must be at least 18")
            @Max(value = 100, message = "Holder age must be at most 100")
            int holderAge,
            @NotNull(message = "Risk tier is required")
            RiskTier riskTier
    ) {
    }

    public record PremiumQuoteResponse(
            BigDecimal annualPremium,
            BigDecimal monthlyPremium,
            BigDecimal baseRate,
            BigDecimal ageFactor,
            BigDecimal riskMultiplier,
            BigDecimal deductibleFactor
    ) {
    }

    public record CreatePolicyRequest(
            Long customerId,
            String customerEmail,
            @NotBlank(message = "Holder name is required")
            String holderName,
            @NotNull(message = "Policy type is required")
            PolicyType policyType,
            @NotNull(message = "Coverage amount is required")
            @DecimalMin(value = "1000.00", message = "Coverage amount must be at least 1000.00")
            BigDecimal coverageAmount,
            @NotNull(message = "Deductible is required")
            @DecimalMin(value = "0.00", message = "Deductible cannot be negative")
            BigDecimal deductible,
            @Min(value = 18, message = "Holder age must be at least 18")
            @Max(value = 100, message = "Holder age must be at most 100")
            int holderAge,
            @NotNull(message = "Risk tier is required")
            RiskTier riskTier,
            LocalDate startDate,
            LocalDate endDate
    ) {
    }

    public record UpdatePolicyRequest(
            @NotBlank(message = "Holder name is required")
            String holderName,
            @NotNull(message = "Policy type is required")
            PolicyType policyType,
            @NotNull(message = "Coverage amount is required")
            @DecimalMin(value = "1000.00", message = "Coverage amount must be at least 1000.00")
            BigDecimal coverageAmount,
            @NotNull(message = "Deductible is required")
            @DecimalMin(value = "0.00", message = "Deductible cannot be negative")
            BigDecimal deductible,
            @Min(value = 18, message = "Holder age must be at least 18")
            @Max(value = 100, message = "Holder age must be at most 100")
            int holderAge,
            @NotNull(message = "Risk tier is required")
            RiskTier riskTier,
            PolicyStatus status,
            LocalDate startDate,
            LocalDate endDate
    ) {
    }

    public record PolicyResponse(
            Long id,
            String policyNumber,
            Long customerId,
            String customerEmail,
            String holderName,
            PolicyType policyType,
            BigDecimal coverageAmount,
            BigDecimal deductible,
            int holderAge,
            RiskTier riskTier,
            BigDecimal annualPremium,
            BigDecimal monthlyPremium,
            PolicyStatus status,
            LocalDate startDate,
            LocalDate endDate,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static PolicyResponse from(PolicyEntity entity) {
            return new PolicyResponse(
                    entity.getId(),
                    entity.getPolicyNumber(),
                    entity.getCustomerId(),
                    entity.getCustomerEmail(),
                    entity.getHolderName(),
                    entity.getPolicyType(),
                    entity.getCoverageAmount(),
                    entity.getDeductible(),
                    entity.getHolderAge(),
                    entity.getRiskTier(),
                    entity.getAnnualPremium(),
                    entity.getMonthlyPremium(),
                    entity.getStatus(),
                    entity.getStartDate(),
                    entity.getEndDate(),
                    entity.getCreatedAt(),
                    entity.getUpdatedAt()
            );
        }
    }
}
