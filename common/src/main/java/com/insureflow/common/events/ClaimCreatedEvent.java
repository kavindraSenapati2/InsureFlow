package com.insureflow.common.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Domain event published when a new insurance claim is submitted.
 */
public record ClaimCreatedEvent(
        UUID eventId,
        Long claimId,
        String claimNumber,
        Long policyId,
        String policyNumber,
        Long customerId,
        String customerEmail,
        BigDecimal claimAmount,
        String description,
        String status,
        boolean policyVerified,
        String correlationId,
        Instant occurredAt
) {
}
