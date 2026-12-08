package com.insureflow.claims.service;

import com.insureflow.claims.web.ClaimsExceptionHandler.PolicyVerificationRejectedException;
import com.insureflow.common.dto.PolicyVerificationResponse;
import com.insureflow.common.web.InsureFlowHeaders;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import java.math.BigDecimal;

/**
 * Verifies policy status and coverage against Policy Service with bounded timeouts
 * and a Resilience4j circuit-breaker fallback on downstream availability errors.
 */
@Component
public class PolicyVerificationClient {

    private static final Logger log = LoggerFactory.getLogger(PolicyVerificationClient.class);

    private final RestClient restClient;
    private final Counter fallbackCounter;

    public PolicyVerificationClient(
            RestClient.Builder builder,
            @Value("${insureflow.policy-service.url:http://localhost:8081}") String baseUrl,
            @Value("${insureflow.policy-service.connect-timeout-ms:1500}") int connectTimeoutMs,
            @Value("${insureflow.policy-service.read-timeout-ms:2000}") int readTimeoutMs,
            MeterRegistry meterRegistry
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);

        this.restClient = builder
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
        this.fallbackCounter = Counter.builder("insureflow.claims.policy_verification.fallback")
                .description("Number of claims submitted under Policy Service fallback verification")
                .register(meterRegistry);
    }

    public record VerificationOutcome(
            boolean verified,
            String policyNumber,
            String note
    ) {
    }

    @CircuitBreaker(name = "policyVerification", fallbackMethod = "verifyFallback")
    public VerificationOutcome verify(Long policyId, BigDecimal claimAmount, String bearerToken) {
        String correlationId = MDC.get(InsureFlowHeaders.MDC_CORRELATION_ID);
        try {
            PolicyVerificationResponse response = restClient.get()
                    .uri("/api/policies/{id}/verify?claimAmount={amount}", policyId, claimAmount)
                    .headers(headers -> {
                        if (bearerToken != null && !bearerToken.isBlank()) {
                            headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken);
                        }
                        if (correlationId != null && !correlationId.isBlank()) {
                            headers.set(InsureFlowHeaders.CORRELATION_ID_HEADER, correlationId);
                        }
                    })
                    .retrieve()
                    .body(PolicyVerificationResponse.class);

            if (response == null) {
                throw new IllegalStateException("Empty verification response from Policy Service");
            }
            if (!response.valid()) {
                throw new PolicyVerificationRejectedException("Policy verification failed: " + response.reason());
            }
            String resolvedNumber = response.policyNumber() != null ? response.policyNumber() : "POL-" + policyId;
            return new VerificationOutcome(true, resolvedNumber, "VERIFIED");
        } catch (HttpClientErrorException ex) {
            throw new PolicyVerificationRejectedException("Policy verification rejected (" + ex.getStatusCode() + ")");
        }
    }

    @SuppressWarnings("unused")
    private VerificationOutcome verifyFallback(Long policyId, BigDecimal claimAmount, String bearerToken, Throwable ex) {
        if (ex instanceof PolicyVerificationRejectedException rejected) {
            throw rejected;
        }
        fallbackCounter.increment();
        log.warn("Policy Service unavailable for policyId={}, applying degraded fallback: {}",
                policyId, ex.getMessage());
        return new VerificationOutcome(
                false,
                "POL-PENDING-" + policyId,
                "DEGRADED_FALLBACK: Policy service unreachable (" + ex.getClass().getSimpleName() + ")"
        );
    }
}
