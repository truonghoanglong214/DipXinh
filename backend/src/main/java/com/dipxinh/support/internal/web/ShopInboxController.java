package com.dipxinh.support.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.support.internal.application.dto.AiClientDtos.StylistCopilotResult;
import com.dipxinh.support.internal.application.service.ShopInboxService;
import com.dipxinh.support.internal.web.dto.ChatWebDtos.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/chat")
public class ShopInboxController {

    private final ShopInboxService inboxService;
    private final ChatSseStreamRegistry sseRegistry;

    public ShopInboxController(ShopInboxService inboxService, ChatSseStreamRegistry sseRegistry) {
        this.inboxService = inboxService;
        this.sseRegistry = sseRegistry;
    }

    @GetMapping("/conversations")
    public ResponseEntity<List<ChatConversationResponse>> listConversations(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false, defaultValue = "ALL") String filter
    ) {
        var list = inboxService.listConversations(shopId, principal.userId(), filter).stream()
            .map(ChatConversationResponse::fromDomain)
            .toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Integer>> getUnreadCount(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(Map.of("unreadCount", inboxService.getUnreadCount(shopId, principal.userId())));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<List<ChatMessageResponse>> listMessages(
        @PathVariable UUID shopId,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var list = inboxService.listMessagesAndMarkRead(shopId, principal.userId(), conversationId).stream()
            .map(ChatMessageResponse::fromDomain)
            .toList();
        return ResponseEntity.ok(list);
    }

    @PostMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<ChatMessageResponse> sendReply(
        @PathVariable UUID shopId,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody SendChatMessageRequest request
    ) {
        var saved = inboxService.sendStaffReply(
            shopId,
            principal.userId(),
            conversationId,
            request != null ? request.body() : null,
            request != null ? request.attachments() : List.of()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ChatMessageResponse.fromDomain(saved));
    }

    @PatchMapping("/conversations/{conversationId}/ai-mode")
    public ResponseEntity<ChatConversationResponse> updateAiMode(
        @PathVariable UUID shopId,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody UpdateAiModeRequest request
    ) {
        var updated = inboxService.updateAiMode(
            shopId, principal.userId(), conversationId, request != null ? request.aiMode() : null
        );
        return ResponseEntity.ok(ChatConversationResponse.fromDomain(updated));
    }

    @PatchMapping("/conversations/{conversationId}/status")
    public ResponseEntity<ChatConversationResponse> updateStatus(
        @PathVariable UUID shopId,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody UpdateConversationStatusRequest request
    ) {
        var updated = inboxService.updateStatus(
            shopId, principal.userId(), conversationId, request != null ? request.status() : null
        );
        return ResponseEntity.ok(ChatConversationResponse.fromDomain(updated));
    }

    @PostMapping("/conversations/{conversationId}/copilot")
    public ResponseEntity<StylistCopilotResult> generateCopilot(
        @PathVariable UUID shopId,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        return ResponseEntity.ok(inboxService.generateCopilotDraft(shopId, principal.userId(), conversationId));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamShopInbox(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        inboxService.authorizeShopStream(shopId, principal.userId());
        return sseRegistry.subscribeShop(shopId);
    }
}
