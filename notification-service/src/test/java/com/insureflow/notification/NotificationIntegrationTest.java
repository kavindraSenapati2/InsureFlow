package com.insureflow.notification;

import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.events.ClaimStatusChangedEvent;
import com.insureflow.common.events.KafkaTopics;
import com.insureflow.common.security.JwtService;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.notification.repository.NotificationRepository;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@ActiveProfiles({"test", "text-logs"})
@EmbeddedKafka(partitions = 1, topics = {KafkaTopics.CLAIM_CREATED, KafkaTopics.CLAIM_STATUS_CHANGED})
class NotificationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private EmbeddedKafkaBroker embeddedKafka;

    @Test
    void consumesKafkaEventsIdempotentlyAndEnforcesRoleAccess() throws Exception {
        Map<String, Object> producerProps = KafkaTestUtils.producerProps(embeddedKafka);
        producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        KafkaTemplate<String, Object> template = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(producerProps));

        UUID duplicateEventId = UUID.randomUUID();
        ClaimCreatedEvent created = new ClaimCreatedEvent(
                duplicateEventId, 101L, "CLM-2026-0101", 10L, "POL-10",
                3L, "c1@insureflow.io", new BigDecimal("2200.00"),
                "Hail damage", "SUBMITTED", true, "corr-notif-1", Instant.now());

        // Publish duplicate ClaimCreatedEvent twice + 1 ClaimStatusChangedEvent
        template.send(KafkaTopics.CLAIM_CREATED, "101", created).get();
        template.send(KafkaTopics.CLAIM_CREATED, "101", created).get();

        ClaimStatusChangedEvent statusChanged = new ClaimStatusChangedEvent(
                UUID.randomUUID(), 101L, "CLM-2026-0101", 10L,
                3L, "c1@insureflow.io", "SUBMITTED", "UNDER_REVIEW",
                2L, "Assigned", "corr-notif-2", Instant.now());
        template.send(KafkaTopics.CLAIM_STATUS_CHANGED, "101", statusChanged).get();

        // Wait up to 10s for Kafka listener to process both unique events (and ignore duplicate)
        long deadline = System.currentTimeMillis() + Duration.ofSeconds(10).toMillis();
        while (notificationRepository.count() < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(150);
        }
        // Small grace period to ensure duplicate delivery has also finished processing
        Thread.sleep(400);

        assertThat(notificationRepository.count()).isEqualTo(2);

        String customer1Token = jwtService.generateToken(new UserPrincipal(3L, "cust1", "c1@insureflow.io", Role.CUSTOMER));
        String customer2Token = jwtService.generateToken(new UserPrincipal(4L, "cust2", "c2@insureflow.io", Role.CUSTOMER));
        String adjusterToken = jwtService.generateToken(new UserPrincipal(2L, "adj1", "adj1@insureflow.io", Role.ADJUSTER));

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer2Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adjusterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        Long firstId = notificationRepository.findAll().get(0).getId();
        mockMvc.perform(patch("/api/notifications/{id}/read", firstId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer2Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/notifications/{id}/read", firstId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/metrics/insureflow.notifications.sent"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").value(2.0));

        mockMvc.perform(get("/actuator/metrics/insureflow.notifications.duplicates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements[0].value").value(1.0));

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk());
    }
}
