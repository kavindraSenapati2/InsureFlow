package com.insureflow.policy.web;

import com.insureflow.common.dto.PolicyVerificationResponse;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.policy.dto.PolicyDtos.CreatePolicyRequest;
import com.insureflow.policy.dto.PolicyDtos.PolicyResponse;
import com.insureflow.policy.dto.PolicyDtos.PremiumCalculationRequest;
import com.insureflow.policy.dto.PolicyDtos.PremiumQuoteResponse;
import com.insureflow.policy.dto.PolicyDtos.UpdatePolicyRequest;
import com.insureflow.policy.service.PolicyService;
import com.insureflow.policy.service.PremiumCalculator;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {

    private final PolicyService policyService;
    private final PremiumCalculator premiumCalculator;

    public PolicyController(PolicyService policyService, PremiumCalculator premiumCalculator) {
        this.policyService = policyService;
        this.premiumCalculator = premiumCalculator;
    }

    @PostMapping("/calculate-premium")
    public PremiumQuoteResponse calculatePremium(@Valid @RequestBody PremiumCalculationRequest request) {
        return premiumCalculator.calculate(request);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PolicyResponse createPolicy(
            @Valid @RequestBody CreatePolicyRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return policyService.createPolicy(request, principal);
    }

    @GetMapping
    public List<PolicyResponse> listPolicies(@AuthenticationPrincipal UserPrincipal principal) {
        return policyService.listPolicies(principal);
    }

    @GetMapping("/{id}")
    public PolicyResponse getPolicy(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return policyService.getPolicy(id, principal);
    }

    @PutMapping("/{id}")
    public PolicyResponse updatePolicy(
            @PathVariable Long id,
            @Valid @RequestBody UpdatePolicyRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return policyService.updatePolicy(id, request, principal);
    }

    @PatchMapping("/{id}/cancel")
    public PolicyResponse cancelPolicy(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return policyService.cancelPolicy(id, principal);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePolicy(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        policyService.cancelPolicy(id, principal);
    }

    @GetMapping("/{id}/verify")
    public PolicyVerificationResponse verifyPolicy(
            @PathVariable Long id,
            @RequestParam(required = false) BigDecimal claimAmount,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return policyService.verifyPolicy(id, claimAmount, principal);
    }
}
