package com.insureflow.notification.service;

import com.insureflow.common.events.ClaimCreatedEvent;
import com.insureflow.common.security.Role;
import com.insureflow.common.security.UserPrincipal;
import com.insureflow.notification.domain.NotificationEntity;
import com.insureflow.notification.repository.NotificationRepository;
import com.insureflow.notification.repository.ProcessedEventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationProcessingServiceTest {

    @Mock
    private ProcessedEventRepository processedEventRepository;
    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private MockEmailSender mockEmailSender;

    private SimpleMeterRegistry meterRegistry;
    private NotificationProcessingService service;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        service = new NotificationProcessingService(
                processedEventRepository,
                notificationRepository,
                mockEmailSender,
                meterRegistry
        );
    }

    @Test
    void processesNewClaimCreatedEventOnceAndSkipsDuplicate() {
        UUID eventId = UUID.randomUUID();
        ClaimCreatedEvent event = new ClaimCreatedEvent(
                eventId, 11L, "CLM-2026-0011", 1L, "POL-1",
                3L, "c1@insureflow.io", new BigDecimal("500.00"),
                "Broken mirror", "SUBMITTED", true, "corr-1", Instant.now());

        when(processedEventRepository.existsById(eventId.toString())).thenReturn(false).thenReturn(true);

        boolean first = service.handleClaimCreated(event);
        boolean second = service.handleClaimCreated(event);

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        verify(notificationRepository).save(any(NotificationEntity.class));
        verify(mockEmailSender).sendMockEmail(anyString(), anyString(), anyString(), anyString());
        assertThat(meterRegistry.counter("insureflow.notifications.sent").count()).isEqualTo(1.0);
        assertThat(meterRegistry.counter("insureflow.notifications.duplicates").count()).isEqualTo(1.0);
    }

    @Test
    void customerCannotAccessAnotherCustomersNotification() {
        NotificationEntity entity = new NotificationEntity();
        entity.setRecipientUserId(3L);
        when(notificationRepository.findById(77L)).thenReturn(Optional.of(entity));

        UserPrincipal otherCustomer = new UserPrincipal(4L, "cust2", "c2@insureflow.io", Role.CUSTOMER);
        assertThatThrownBy(() -> service.getNotification(77L, otherCustomer))
                .isInstanceOf(AccessDeniedException.class);
        verify(mockEmailSender, never()).sendMockEmail(anyString(), anyString(), anyString(), anyString());
    }
}
