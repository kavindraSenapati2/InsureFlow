package com.insureflow.notification.web;

import com.insureflow.common.security.UserPrincipal;
import com.insureflow.notification.dto.NotificationDtos.NotificationResponse;
import com.insureflow.notification.service.NotificationProcessingService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationProcessingService processingService;

    public NotificationController(NotificationProcessingService processingService) {
        this.processingService = processingService;
    }

    @GetMapping
    public List<NotificationResponse> list(
            @RequestParam(required = false) Long claimId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return processingService.listNotifications(claimId, principal);
    }

    @GetMapping("/{id}")
    public NotificationResponse getById(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return processingService.getNotification(id, principal);
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse markAsRead(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return processingService.markAsRead(id, principal);
    }
}
