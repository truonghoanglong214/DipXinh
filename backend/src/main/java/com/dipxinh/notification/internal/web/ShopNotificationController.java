package com.dipxinh.notification.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.notification.internal.application.service.ShopNotificationService;
import com.dipxinh.notification.internal.web.dto.NotificationResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/notifications")
public class ShopNotificationController {

    private final ShopNotificationService notificationService;

    public ShopNotificationController(ShopNotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<NotificationResponse.NotificationListResponse> listNotifications(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(notificationService.listNotifications(shopId, principal.userId()));
    }

    @PostMapping("/{notificationId}/read")
    public ResponseEntity<NotificationResponse> markRead(
        @PathVariable UUID shopId,
        @PathVariable UUID notificationId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(notificationService.markRead(shopId, notificationId, principal.userId()));
    }

    @PostMapping("/read-all")
    public ResponseEntity<Map<String, Integer>> markAllRead(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        int updated = notificationService.markAllRead(shopId, principal.userId());
        return ResponseEntity.ok(Map.of("updated", updated));
    }
}
