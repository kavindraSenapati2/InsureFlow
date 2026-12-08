package com.insureflow.common.dto;

import java.math.BigDecimal;

/**
 * Policy verification response returned by Policy Service and consumed by Claims Service.
 */
public record PolicyVerificationResponse(
        boolean valid,
        Long policyId,
        String policyNumber,
        Long customerId,
        String customerEmail,
        BigDecimal coverageAmount,
        String status,
        String reason
) {
}
