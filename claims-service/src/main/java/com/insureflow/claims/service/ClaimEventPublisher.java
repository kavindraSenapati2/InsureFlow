package com.insureflow.claims.service;

import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.events.ClaimStatusChangedEvent;
import com.insureflow.common.events.KafkaTopics;
import com.insureflow.common.web.InsureFlowHeaders;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;

/**
 * Publishes claim lifecycle events to Kafka keyed by claimId and tagged with correlationId.
 */
@Component
public class ClaimEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ClaimEventPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public ClaimEventPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publishClaimCreated(ClaimCreatedEvent event) {
        sendWithCorrelation(KafkaTopics.CLAIM_CREATED, String.valueOf(event.claimId()), event, event.correlationId());
        log.info("Published ClaimCreatedEvent eventId={} claimNumber={}", event.eventId(), event.claimNumber());
    }

    public void publishClaimStatusChanged(ClaimStatusChangedEvent event) {
        sendWithCorrelation(KafkaTopics.CLAIM_STATUS_CHANGED, String.valueOf(event.claimId()), event, event.correlationId());
        log.info("Published ClaimStatusChangedEvent eventId={} claimNumber={} {}->{}",
                event.eventId(), event.claimNumber(), event.previousStatus(), event.newStatus());
    }

    private void sendWithCorrelation(String topic, String key, Object payload, String correlationId) {
        ProducerRecord<String, Object> record = new ProducerRecord<>(topic, key, payload);
        if (correlationId != null && !correlationId.isBlank()) {
            record.headers().add(InsureFlowHeaders.CORRELATION_ID_HEADER, correlationId.getBytes(StandardCharsets.UTF_8));
        }
        kafkaTemplate.send(record);
    }
}
