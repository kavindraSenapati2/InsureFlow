package com.insureflow.notification.dto;

import com.insureflow.notification.domain.NotificationEntity;
import java.time.Instant;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationResponse(
            Long id,
            String eventId,
            Long claimId,
            String claimNumber,
            Long recipientUserId,
            String recipientEmail,
            String eventType,
            String subject,
            String body,
            String deliveryStatus,
            boolean read,
            String correlationId,
            Instant createdAt
    ) {
        public static NotificationResponse from(NotificationEntity entity) {
            return new NotificationResponse(
                    entity.getId(),
                    entity.getEventId(),
                    entity.getClaimId(),
                    entity.getClaimNumber(),
                    entity.getRecipientUserId(),
                    entity.getRecipientEmail(),
                    entity.getEventType(),
                    entity.getSubject(),
                    entity.getBody(),
                    entity.getDeliveryStatus(),
                    entity.isRead(),
                    entity.getCorrelationId(),
                    entity.getCreatedAt()
            );
        }
    }
}
