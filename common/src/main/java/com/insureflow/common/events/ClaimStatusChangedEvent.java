package com.insureflow.common.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain event published whenever a claim transitions between workflow statuses.
 */
public record ClaimStatusChangedEvent(
        UUID eventId,
        Long claimId,
        String claimNumber,
        Long policyId,
        Long customerId,
        String customerEmail,
        String previousStatus,
        String newStatus,
        Long reviewerId,
        String reviewNotes,
        String correlationId,
        Instant occurredAt
) {
}
