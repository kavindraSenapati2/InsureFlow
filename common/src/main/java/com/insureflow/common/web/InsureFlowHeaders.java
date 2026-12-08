package com.insureflow.common.web;

/**
 * Shared HTTP, Kafka, and MDC header constants.
 */
public final class InsureFlowHeaders {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-Id";
    public static final String MDC_CORRELATION_ID = "correlationId";
    public static final String MDC_USER_ID = "userId";

    private InsureFlowHeaders() {
    }
}
