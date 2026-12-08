package com.insureflow.claims.dto;

import com.insureflow.claims.domain.ClaimEntity;
import com.insureflow.claims.domain.ClaimStatus;
import com.insureflow.claims.domain.ClaimStatusHistoryEntity;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ClaimDtos {

    private ClaimDtos() {
    }

    public record CreateClaimRequest(
            @NotNull(message = "Policy ID is required")
            Long policyId,
            @NotNull(message = "Incident date is required")
            @PastOrPresent(message = "Incident date cannot be in the future")
            LocalDate incidentDate,
            @NotNull(message = "Claim amount is required")
            @DecimalMin(value = "1.00", message = "Claim amount must be at least 1.00")
            BigDecimal claimAmount,
            @NotBlank(message = "Description is required")
            @Size(min = 10, max = 1000, message = "Description must be between 10 and 1000 characters")
            String description
    ) {
    }

    public record UpdateClaimStatusRequest(
            @NotNull(message = "New status is required")
            ClaimStatus status,
            @Size(max = 1000, message = "Review notes cannot exceed 1000 characters")
            String reviewNotes
    ) {
    }

    public record ClaimHistoryItem(
            Long id,
            ClaimStatus fromStatus,
            ClaimStatus toStatus,
            Long changedBy,
            String notes,
            Instant changedAt
    ) {
        public static ClaimHistoryItem from(ClaimStatusHistoryEntity e) {
            return new ClaimHistoryItem(
                    e.getId(),
                    e.getFromStatus(),
                    e.getToStatus(),
                    e.getChangedBy(),
                    e.getNotes(),
                    e.getChangedAt()
            );
        }
    }

    public record ClaimResponse(
            Long id,
            String claimNumber,
            Long policyId,
            String policyNumber,
            Long customerId,
            String customerEmail,
            LocalDate incidentDate,
            BigDecimal claimAmount,
            String description,
            ClaimStatus status,
            boolean policyVerified,
            String verificationNote,
            Long reviewerId,
            String reviewNotes,
            Instant createdAt,
            Instant updatedAt,
            List<ClaimHistoryItem> history
    ) {
        public static ClaimResponse from(ClaimEntity entity, List<ClaimStatusHistoryEntity> history) {
            return new ClaimResponse(
                    entity.getId(),
                    entity.getClaimNumber(),
                    entity.getPolicyId(),
                    entity.getPolicyNumber(),
                    entity.getCustomerId(),
                    entity.getCustomerEmail(),
                    entity.getIncidentDate(),
                    entity.getClaimAmount(),
                    entity.getDescription(),
                    entity.getStatus(),
                    entity.isPolicyVerified(),
                    entity.getVerificationNote(),
                    entity.getReviewerId(),
                    entity.getReviewNotes(),
                    entity.getCreatedAt(),
                    entity.getUpdatedAt(),
                    history.stream().map(ClaimHistoryItem::from).toList()
            );
        }
    }
}
