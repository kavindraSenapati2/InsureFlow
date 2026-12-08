package com.insureflow.policy.service;

import com.insureflow.policy.domain.PolicyType;
import com.insureflow.policy.domain.RiskTier;
import com.insureflow.policy.dto.PolicyDtos.PremiumCalculationRequest;
import com.insureflow.policy.dto.PolicyDtos.PremiumQuoteResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.Map;

/**
 * Deterministic actuarial-style premium engine parameterized by policy type,
 * age bracket, risk tier, and deductible ratio.
 */
@Service
public class PremiumCalculator {

    private static final BigDecimal MINIMUM_ANNUAL_PREMIUM = new BigDecimal("180.00");
    private static final BigDecimal MONTHS_IN_YEAR = new BigDecimal("12");

    private static final Map<PolicyType, BigDecimal> BASE_RATES = new EnumMap<>(PolicyType.class);
    private static final Map<RiskTier, BigDecimal> RISK_MULTIPLIERS = new EnumMap<>(RiskTier.class);

    static {
        BASE_RATES.put(PolicyType.AUTO, new BigDecimal("0.0240"));
        BASE_RATES.put(PolicyType.HOME, new BigDecimal("0.0120"));
        BASE_RATES.put(PolicyType.HEALTH, new BigDecimal("0.0350"));
        BASE_RATES.put(PolicyType.LIFE, new BigDecimal("0.0180"));

        RISK_MULTIPLIERS.put(RiskTier.LOW, new BigDecimal("0.85"));
        RISK_MULTIPLIERS.put(RiskTier.MEDIUM, new BigDecimal("1.00"));
        RISK_MULTIPLIERS.put(RiskTier.HIGH, new BigDecimal("1.45"));
    }

    private final Counter calculationCounter;

    public PremiumCalculator(MeterRegistry meterRegistry) {
        this.calculationCounter = Counter.builder("insureflow.premium.calculations")
                .description("Total number of policy premium calculations executed")
                .register(meterRegistry);
    }

    public PremiumQuoteResponse calculate(PremiumCalculationRequest request) {
        if (request.deductible().compareTo(request.coverageAmount()) >= 0) {
            throw new IllegalArgumentException("Deductible must be less than coverage amount");
        }

        BigDecimal baseRate = BASE_RATES.get(request.policyType());
        BigDecimal ageFactor = resolveAgeFactor(request.holderAge());
        BigDecimal riskMultiplier = RISK_MULTIPLIERS.get(request.riskTier());
        BigDecimal deductibleFactor = resolveDeductibleFactor(request.coverageAmount(), request.deductible());

        BigDecimal rawAnnual = request.coverageAmount()
                .multiply(baseRate)
                .multiply(ageFactor)
                .multiply(riskMultiplier)
                .multiply(deductibleFactor)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal annualPremium = rawAnnual.max(MINIMUM_ANNUAL_PREMIUM);
        BigDecimal monthlyPremium = annualPremium.divide(MONTHS_IN_YEAR, 2, RoundingMode.HALF_UP);

        calculationCounter.increment();
        return new PremiumQuoteResponse(
                annualPremium,
                monthlyPremium,
                baseRate,
                ageFactor,
                riskMultiplier,
                deductibleFactor
        );
    }

    private BigDecimal resolveAgeFactor(int holderAge) {
        if (holderAge < 25) {
            return new BigDecimal("1.35");
        }
        if (holderAge > 55) {
            return new BigDecimal("1.25");
        }
        return new BigDecimal("1.00");
    }

    private BigDecimal resolveDeductibleFactor(BigDecimal coverageAmount, BigDecimal deductible) {
        BigDecimal ratio = deductible.divide(coverageAmount, 4, RoundingMode.HALF_UP);
        BigDecimal credit = ratio.multiply(new BigDecimal("2.0")).min(new BigDecimal("0.25"));
        return BigDecimal.ONE.subtract(credit).max(new BigDecimal("0.75")).setScale(4, RoundingMode.HALF_UP);
    }
}
