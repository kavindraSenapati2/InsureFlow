package com.insureflow.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Logs simulated outbound notification emails with structured fields for observability.
 */
@Component
public class MockEmailSender {

    private static final Logger log = LoggerFactory.getLogger(MockEmailSender.class);

    public void sendMockEmail(String recipientEmail, String subject, String body, String claimNumber) {
        log.info("MOCK_EMAIL_SENT to={} claimNumber={} subject=\"{}\" body=\"{}\"",
                recipientEmail, claimNumber, subject, body);
    }
}
