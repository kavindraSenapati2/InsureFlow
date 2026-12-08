package com.insureflow.notification.repository;

import com.insureflow.notification.domain.NotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    List<NotificationEntity> findByRecipientUserIdOrderByCreatedAtDesc(Long recipientUserId);
    List<NotificationEntity> findByClaimIdOrderByCreatedAtDesc(Long claimId);
    List<NotificationEntity> findByRecipientUserIdAndClaimIdOrderByCreatedAtDesc(Long recipientUserId, Long claimId);
    List<NotificationEntity> findAllByOrderByCreatedAtDesc();
}
