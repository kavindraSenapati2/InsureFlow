package com.insureflow.policy.service;

import com.insureflow.common.security.Role;
import com.insureflow.policy.domain.PolicyEntity;
import com.insureflow.policy.domain.PolicyStatus;
import com.insureflow.policy.domain.PolicyType;
import com.insureflow.policy.domain.RiskTier;
import com.insureflow.policy.domain.UserEntity;
import com.insureflow.policy.dto.PolicyDtos.PremiumCalculationRequest;
import com.insureflow.policy.dto.PolicyDtos.PremiumQuoteResponse;
import com.insureflow.policy.repository.PolicyRepository;
import com.insureflow.policy.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Populates local development demo users and starter policies when the database is empty.
 */
@Component
@ConditionalOnProperty(prefix = "insureflow.seed", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SeedDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataInitializer.class);

    private final UserRepository userRepository;
    private final PolicyRepository policyRepository;
    private final PasswordEncoder passwordEncoder;
    private final PremiumCalculator premiumCalculator;

    public SeedDataInitializer(
            UserRepository userRepository,
            PolicyRepository policyRepository,
            PasswordEncoder passwordEncoder,
            PremiumCalculator premiumCalculator
    ) {
        this.userRepository = userRepository;
        this.policyRepository = policyRepository;
        this.passwordEncoder = passwordEncoder;
        this.premiumCalculator = premiumCalculator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }

        UserEntity admin = createUser("admin", "admin@insureflow.io", "System Admin", "Admin@123", Role.ADMIN);
        createUser("adjuster1", "adjuster1@insureflow.io", "Maya Patel (Adjuster)", "Adjuster@123", Role.ADJUSTER);
        UserEntity customer1 = createUser("customer1", "customer1@insureflow.io", "Alex Rivera", "Customer@123", Role.CUSTOMER);
        UserEntity customer2 = createUser("customer2", "customer2@insureflow.io", "Priya Nair", "Customer@123", Role.CUSTOMER);

        if (policyRepository.count() == 0) {
            seedPolicy("POL-2026-AUTO01", customer1, PolicyType.AUTO, new BigDecimal("50000.00"), new BigDecimal("1000.00"), 34, RiskTier.LOW);
            seedPolicy("POL-2026-HOME01", customer1, PolicyType.HOME, new BigDecimal("250000.00"), new BigDecimal("2500.00"), 34, RiskTier.MEDIUM);
            seedPolicy("POL-2026-HLTH02", customer2, PolicyType.HEALTH, new BigDecimal("100000.00"), new BigDecimal("1500.00"), 29, RiskTier.LOW);
        }

        log.info("Seeded {} demo users (adminId={}) and starter policies", userRepository.count(), admin.getId());
    }

    private UserEntity createUser(String username, String email, String fullName, String rawPassword, Role role) {
        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setEmail(email);
        user.setFullName(fullName);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        return userRepository.save(user);
    }

    private void seedPolicy(
            String policyNumber,
            UserEntity owner,
            PolicyType type,
            BigDecimal coverage,
            BigDecimal deductible,
            int age,
            RiskTier riskTier
    ) {
        PremiumQuoteResponse quote = premiumCalculator.calculate(
                new PremiumCalculationRequest(type, coverage, deductible, age, riskTier));
        PolicyEntity policy = new PolicyEntity();
        policy.setPolicyNumber(policyNumber);
        policy.setCustomerId(owner.getId());
        policy.setCustomerEmail(owner.getEmail());
        policy.setHolderName(owner.getFullName());
        policy.setPolicyType(type);
        policy.setCoverageAmount(coverage);
        policy.setDeductible(deductible);
        policy.setHolderAge(age);
        policy.setRiskTier(riskTier);
        policy.setAnnualPremium(quote.annualPremium());
        policy.setMonthlyPremium(quote.monthlyPremium());
        policy.setStatus(PolicyStatus.ACTIVE);
        policy.setStartDate(LocalDate.now().minusMonths(1));
        policy.setEndDate(LocalDate.now().plusMonths(11));
        policyRepository.save(policy);
    }
}
