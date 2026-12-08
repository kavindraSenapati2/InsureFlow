package com.insureflow.claims;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.events.ClaimStatusChangedEvent;
import com.insureflow.common.events.KafkaTopics;
import com.insureflow.common.security.JwtService;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.common.web.InsureFlowHeaders;
import com.sun.net.httpserver.HttpServer;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@ActiveProfiles({"test", "text-logs"})
@EmbeddedKafka(partitions = 1, topics = {KafkaTopics.CLAIM_CREATED, KafkaTopics.CLAIM_STATUS_CHANGED})
class ClaimsIntegrationTest {

    private static HttpServer mockPolicyServer;
    private static final AtomicInteger MOCK_MODE = new AtomicInteger(0); // 0=valid, 1=invalid, 2=slow timeout

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafka;

    @BeforeAll
    static void startMockPolicyServer() throws IOException {
        mockPolicyServer = HttpServer.create(new InetSocketAddress(0), 0);
        mockPolicyServer.createContext("/api/policies/", exchange -> {
            int mode = MOCK_MODE.get();
            if (mode == 2) {
                try {
                    Thread.sleep(900);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            String payload;
            int statusCode = 200;
            if (mode == 1) {
                payload = """
                        {"valid":false,"policyId":2,"policyNumber":"POL-CANCELLED","customerId":3,"customerEmail":"c1@insureflow.io","coverageAmount":10000.00,"status":"CANCELLED","reason":"Policy is not active"}
                        """;
            } else {
                payload = """
                        {"valid":true,"policyId":1,"policyNumber":"POL-2026-AUTO01","customerId":3,"customerEmail":"c1@insureflow.io","coverageAmount":50000.00,"status":"ACTIVE","reason":"VERIFIED"}
                        """;
            }
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        mockPolicyServer.start();
    }

    @AfterAll
    static void stopMockPolicyServer() {
        if (mockPolicyServer != null) {
            mockPolicyServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void overridePolicyUrl(DynamicPropertyRegistry registry) {
        registry.add("insureflow.policy-service.url", () -> "http://localhost:" + mockPolicyServer.getAddress().getPort());
    }

    @Test
    void submitClaimPublishesKafkaEventsAndEnforcesWorkflowAndFallback() throws Exception {
        String customerToken = jwtService.generateToken(new UserPrincipal(3L, "customer1", "c1@insureflow.io", Role.CUSTOMER));
        String adjusterToken = jwtService.generateToken(new UserPrincipal(2L, "adjuster1", "adj@insureflow.io", Role.ADJUSTER));

        // 1. Valid policy verification -> SUBMITTED + ClaimCreatedEvent on Kafka
        MOCK_MODE.set(0);
        String claimReq = """
                {
                  "policyId": 1,
                  "incidentDate": "2026-11-20",
                  "claimAmount": 3250.00,
                  "description": "Front windshield crack from highway debris impact"
                }
                """;
        MvcResult createResult = mockMvc.perform(post("/api/claims")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .header(InsureFlowHeaders.CORRELATION_ID_HEADER, "corr-claim-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(claimReq))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.policyVerified").value(true))
                .andExpect(jsonPath("$.policyNumber").value("POL-2026-AUTO01"))
                .andReturn();

        JsonNode createdClaim = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long claimId = createdClaim.get("id").asLong();

        try (Consumer<String, ClaimCreatedEvent> createdConsumer = createConsumer("group-created", ClaimCreatedEvent.class)) {
            embeddedKafka.consumeFromAnEmbeddedTopic(createdConsumer, KafkaTopics.CLAIM_CREATED);
            ConsumerRecord<String, ClaimCreatedEvent> rec = KafkaTestUtils.getSingleRecord(
                    createdConsumer, KafkaTopics.CLAIM_CREATED, Duration.ofSeconds(10));
            assertThat(rec.value().claimId()).isEqualTo(claimId);
            assertThat(rec.value().correlationId()).isEqualTo("corr-claim-1");
            assertThat(new String(rec.headers().lastHeader(InsureFlowHeaders.CORRELATION_ID_HEADER).value(), StandardCharsets.UTF_8))
                    .isEqualTo("corr-claim-1");
        }

        // 2. Customer cannot transition claim status -> 403
        mockMvc.perform(patch("/api/claims/{id}/status", claimId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"UNDER_REVIEW\",\"reviewNotes\":\"Attempt\"}"))
                .andExpect(status().isForbidden());

        // 3. Adjuster transitions SUBMITTED -> UNDER_REVIEW -> APPROVED
        mockMvc.perform(patch("/api/claims/{id}/status", claimId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adjusterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"UNDER_REVIEW\",\"reviewNotes\":\"Assigned to adjuster queue\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));

        mockMvc.perform(patch("/api/claims/{id}/status", claimId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adjusterToken)
                        .header(InsureFlowHeaders.CORRELATION_ID_HEADER, "corr-approve-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"reviewNotes\":\"Repair estimate verified\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.history.length()").value(3));

        try (Consumer<String, ClaimStatusChangedEvent> statusConsumer = createConsumer("group-status", ClaimStatusChangedEvent.class)) {
            embeddedKafka.consumeFromAnEmbeddedTopic(statusConsumer, KafkaTopics.CLAIM_STATUS_CHANGED);
            var records = KafkaTestUtils.getRecords(statusConsumer, Duration.ofSeconds(10));
            assertThat(records.count()).isGreaterThanOrEqualTo(2);
        }

        // 4. Invalid policy rejection does NOT trigger fallback -> 400
        MOCK_MODE.set(1);
        mockMvc.perform(post("/api/claims")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(claimReq))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Policy verification failed: Policy is not active"));

        // 5. Downstream timeout triggers graceful fallback -> 201 with policyVerified=false
        MOCK_MODE.set(2);
        mockMvc.perform(post("/api/claims")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(claimReq))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.policyVerified").value(false));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/metrics/insureflow.claims.policy_verification.fallback"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").value(1.0));

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk());
    }

    private <T> Consumer<String, T> createConsumer(String groupId, Class<T> valueType) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(groupId, "true", embeddedKafka);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        JsonDeserializer<T> jsonDeserializer = new JsonDeserializer<>(valueType, false);
        jsonDeserializer.addTrustedPackages("com.insureflow.common.events");
        return new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), jsonDeserializer).createConsumer();
    }
}
