package com.insureflow.common.events;

/**
 * Canonical Kafka topic names used across Claims and Notification services.
 */
public final class KafkaTopics {

    public static final String CLAIM_CREATED = "insureflow.claims.created";
    public static final String CLAIM_STATUS_CHANGED = "insureflow.claims.status-changed";

    private KafkaTopics() {
    }
}
