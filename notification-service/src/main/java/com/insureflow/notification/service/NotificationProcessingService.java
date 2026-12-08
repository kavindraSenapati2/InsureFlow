package com.insureflow.notification.service;

import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.events.ClaimStatusChangedEvent;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.common.web.InsureFlowHeaders;
import com.insureflow.notification.domain.NotificationEntity;
import com.insureflow.notification.domain.ProcessedEventEntity;
import com.insureflow.notification.dto.NotificationDtos.NotificationResponse;
import com.insureflow.notification.repository.NotificationRepository;
import com.insureflow.notification.repository.ProcessedEventRepository;
import com.insureflow.notification.web.NotificationExceptionHandler.NotificationNotFoundException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

/**
 * Idempotent claim event consumer and notification query service.
 */
@Service
public class NotificationProcessingService {

    private static final Logger log = LoggerFactory.getLogger(NotificationProcessingService.class);
    private static final String DELIVERY_SENT_MOCK = "SENT_MOCK";

    private final ProcessedEventRepository processedEventRepository;
    private final NotificationRepository notificationRepository;
    private final MockEmailSender mockEmailSender;
    private final Counter notificationsSentCounter;
    private final Counter duplicatesIgnoredCounter;

    public NotificationProcessingService(
            ProcessedEventRepository processedEventRepository,
            NotificationRepository notificationRepository,
            MockEmailSender mockEmailSender,
            MeterRegistry meterRegistry
    ) {
        this.processedEventRepository = processedEventRepository;
        this.notificationRepository = notificationRepository;
        this.mockEmailSender = mockEmailSender;
        this.notificationsSentCounter = Counter.builder("insureflow.notifications.sent")
                .description("Total notifications persisted and mock-dispatched")
                .register(meterRegistry);
        this.duplicatesIgnoredCounter = Counter.builder("insureflow.notifications.duplicates")
                .description("Duplicate Kafka events skipped by idempotency guard")
                .register(meterRegistry);
    }

    @Transactional
    public boolean handleClaimCreated(ClaimCreatedEvent event) {
        String eventId = event.eventId().toString();
        String subject = "Claim " + event.claimNumber() + " Submitted";
        String body = String.format(
                "Your claim %s under policy %s for $%s was received with status %s (policyVerified=%s).",
                event.claimNumber(), event.policyNumber(), event.claimAmount(),
                event.status(), event.policyVerified());

        return processIdempotently(
                eventId,
                "CLAIM_CREATED",
                event.claimId(),
                event.claimNumber(),
                event.customerId(),
                event.customerEmail(),
                subject,
                body,
                event.correlationId()
        );
    }

    @Transactional
    public boolean handleClaimStatusChanged(ClaimStatusChangedEvent event) {
        String eventId = event.eventId().toString();
        String subject = "Claim " + event.claimNumber() + " Status Updated: " + event.newStatus();
        String notesPart = (event.reviewNotes() != null && !event.reviewNotes().isBlank())
                ? " Notes: " + event.reviewNotes()
                : "";
        String body = String.format(
                "Your claim %s moved from %s to %s.%s",
                event.claimNumber(), event.previousStatus(), event.newStatus(), notesPart);

        return processIdempotently(
                eventId,
                "CLAIM_STATUS_CHANGED",
                event.claimId(),
                event.claimNumber(),
                event.customerId(),
                event.customerEmail(),
                subject,
                body,
                event.correlationId()
        );
    }

    private boolean processIdempotently(
            String eventId,
            String eventType,
            Long claimId,
            String claimNumber,
            Long recipientUserId,
            String recipientEmail,
            String subject,
            String body,
            String correlationId
    ) {
        String previousCorr = MDC.get(InsureFlowHeaders.MDC_CORRELATION_ID);
        if (correlationId != null && !correlationId.isBlank()) {
            MDC.put(InsureFlowHeaders.MDC_CORRELATION_ID, correlationId);
        }
        try {
            if (processedEventRepository.existsById(eventId)) {
                duplicatesIgnoredCounter.increment();
                log.info("Skipping duplicate eventId={} eventType={} claimNumber={}",
                        eventId, eventType, claimNumber);
                return false;
            }

            try {
                processedEventRepository.saveAndFlush(new ProcessedEventEntity(eventId, eventType));
            } catch (DataIntegrityViolationException ex) {
                duplicatesIgnoredCounter.increment();
                log.info("Concurrent duplicate detected for eventId={}", eventId);
                return false;
            }

            NotificationEntity notification = new NotificationEntity();
            notification.setEventId(eventId);
            notification.setClaimId(claimId);
            notification.setClaimNumber(claimNumber);
            notification.setRecipientUserId(recipientUserId);
            notification.setRecipientEmail(recipientEmail);
            notification.setEventType(eventType);
            notification.setSubject(subject);
            notification.setBody(body);
            notification.setDeliveryStatus(DELIVERY_SENT_MOCK);
            notification.setRead(false);
            notification.setCorrelationId(correlationId);
            notificationRepository.save(notification);

            mockEmailSender.sendMockEmail(recipientEmail, subject, body, claimNumber);
            notificationsSentCounter.increment();
            return true;
        } finally {
            if (previousCorr != null) {
                MDC.put(InsureFlowHeaders.MDC_CORRELATION_ID, previousCorr);
            } else {
                MDC.remove(InsureFlowHeaders.MDC_CORRELATION_ID);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> listNotifications(Long claimId, UserPrincipal caller) {
        List<NotificationEntity> results;
        if (caller.isStaff()) {
            results = claimId != null
                    ? notificationRepository.findByClaimIdOrderByCreatedAtDesc(claimId)
                    : notificationRepository.findAllByOrderByCreatedAtDesc();
        } else {
            results = claimId != null
                    ? notificationRepository.findByRecipientUserIdAndClaimIdOrderByCreatedAtDesc(caller.userId(), claimId)
                    : notificationRepository.findByRecipientUserIdOrderByCreatedAtDesc(caller.userId());
        }
        return results.stream().map(NotificationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public NotificationResponse getNotification(Long id, UserPrincipal caller) {
        NotificationEntity entity = findOrThrow(id);
        enforceReadAccess(entity, caller);
        return NotificationResponse.from(entity);
    }

    @Transactional
    public NotificationResponse markAsRead(Long id, UserPrincipal caller) {
        NotificationEntity entity = findOrThrow(id);
        if (!caller.isAdmin() && !entity.getRecipientUserId().equals(caller.userId())) {
            throw new AccessDeniedException("Only the recipient or an admin can mark this notification read");
        }
        entity.setRead(true);
        return NotificationResponse.from(notificationRepository.save(entity));
    }

    private NotificationEntity findOrThrow(Long id) {
        return notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException("Notification " + id + " not found"));
    }

    private void enforceReadAccess(NotificationEntity entity, UserPrincipal caller) {
        if (!caller.isStaff() && !entity.getRecipientUserId().equals(caller.userId())) {
            throw new AccessDeniedException("Customers can only view their own notifications");
        }
    }
}
