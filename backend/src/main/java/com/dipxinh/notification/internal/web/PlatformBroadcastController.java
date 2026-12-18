package com.dipxinh.notification.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.notification.internal.application.service.PlatformBroadcastService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/v1/platform/notifications")
public class PlatformBroadcastController {

    public record BroadcastRequest(
        @NotBlank(message = "Phạm vi gửi không được để trống")
        String targetScope,
        UUID shopId,
        @NotBlank(message = "Tiêu đề thông báo không được để trống")
        @Size(max = 120, message = "Tiêu đề tối đa 120 ký tự")
        String title,
        @NotBlank(message = "Nội dung thông báo không được để trống")
        @Size(max = 1000, message = "Nội dung tối đa 1000 ký tự")
        String message
    ) {}

    public record BroadcastResponse(int shopCount, int recipientCount) {}

    private final PlatformBroadcastService platformBroadcastService;

    public PlatformBroadcastController(PlatformBroadcastService platformBroadcastService) {
        this.platformBroadcastService = platformBroadcastService;
    }

    @PostMapping("/broadcast")
    public ResponseEntity<BroadcastResponse> broadcast(
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody BroadcastRequest request
    ) {
        var result = platformBroadcastService.broadcastAnnouncement(
            principal.userId(),
            request.targetScope(),
            request.shopId(),
            request.title(),
            request.message()
        );
        return ResponseEntity.ok(new BroadcastResponse(result.shopCount(), result.recipientCount()));
    }
}
