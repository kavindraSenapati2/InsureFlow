package com.insureflow.policy.service;

import com.insureflow.policy.domain.PolicyType;
import com.insureflow.policy.domain.RiskTier;
import com.insureflow.policy.dto.PolicyDtos.PremiumCalculationRequest;
import com.insureflow.policy.dto.PolicyDtos.PremiumQuoteResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PremiumCalculatorTest {

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final PremiumCalculator calculator = new PremiumCalculator(meterRegistry);

    @Test
    void calculatesStandardAutoPremiumAndIncrementsMetric() {
        PremiumQuoteResponse quote = calculator.calculate(new PremiumCalculationRequest(
                PolicyType.AUTO,
                new BigDecimal("50000.00"),
                new BigDecimal("1000.00"),
                35,
                RiskTier.MEDIUM
        ));

        // 50000 * 0.024 * 1.00 * 1.00 * (1 - 0.04) = 1152.00
        assertThat(quote.annualPremium()).isEqualByComparingTo("1152.00");
        assertThat(quote.monthlyPremium()).isEqualByComparingTo("96.00");
        assertThat(meterRegistry.counter("insureflow.premium.calculations").count()).isEqualTo(1.0);
    }

    @Test
    void appliesYoungDriverAndHighRiskSurcharges() {
        PremiumQuoteResponse quote = calculator.calculate(new PremiumCalculationRequest(
                PolicyType.HEALTH,
                new BigDecimal("100000.00"),
                new BigDecimal("0.00"),
                21,
                RiskTier.HIGH
        ));

        // 100000 * 0.035 * 1.35 * 1.45 * 1.0 = 6851.25
        assertThat(quote.annualPremium()).isEqualByComparingTo("6851.25");
    }

    @Test
    void enforcesMinimumAnnualPremiumFloor() {
        PremiumQuoteResponse quote = calculator.calculate(new PremiumCalculationRequest(
                PolicyType.HOME,
                new BigDecimal("1000.00"),
                new BigDecimal("200.00"),
                40,
                RiskTier.LOW
        ));

        assertThat(quote.annualPremium()).isEqualByComparingTo("180.00");
        assertThat(quote.monthlyPremium()).isEqualByComparingTo("15.00");
    }

    @Test
    void rejectsDeductibleGreaterOrEqualToCoverage() {
        assertThatThrownBy(() -> calculator.calculate(new PremiumCalculationRequest(
                PolicyType.AUTO,
                new BigDecimal("5000.00"),
                new BigDecimal("5000.00"),
                30,
                RiskTier.LOW
        ))).isInstanceOf(IllegalArgumentException.class);
    }
}
