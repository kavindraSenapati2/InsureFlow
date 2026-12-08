package com.insureflow.notification.service;

import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.events.ClaimStatusChangedEvent;
import com.insureflow.common.events.KafkaTopics;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Kafka listener delegating claim lifecycle events to the idempotent notification processor.
 */
@Component
public class ClaimEventConsumer {

    private final NotificationProcessingService processingService;

    public ClaimEventConsumer(NotificationProcessingService processingService) {
        this.processingService = processingService;
    }

    @KafkaListener(topics = KafkaTopics.CLAIM_CREATED, groupId = "${spring.kafka.consumer.group-id}")
    public void onClaimCreated(ClaimCreatedEvent event) {
        processingService.handleClaimCreated(event);
    }

    @KafkaListener(topics = KafkaTopics.CLAIM_STATUS_CHANGED, groupId = "${spring.kafka.consumer.group-id}")
    public void onClaimStatusChanged(ClaimStatusChangedEvent event) {
        processingService.handleClaimStatusChanged(event);
    }
}
