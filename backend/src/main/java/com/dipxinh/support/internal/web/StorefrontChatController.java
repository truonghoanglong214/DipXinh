package com.dipxinh.support.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.support.internal.application.dto.AiClientDtos.UploadedSupportMedia;
import com.dipxinh.support.internal.application.service.StorefrontChatService;
import com.dipxinh.support.internal.web.dto.ChatWebDtos.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/storefront/shops/{slug}/chat")
public class StorefrontChatController {

    private static final String HEADER_VISITOR_TOKEN = "X-Visitor-Token";

    private final StorefrontChatService chatService;
    private final ChatSseStreamRegistry sseRegistry;

    public StorefrontChatController(StorefrontChatService chatService, ChatSseStreamRegistry sseRegistry) {
        this.chatService = chatService;
        this.sseRegistry = sseRegistry;
    }

    @PostMapping("/conversations")
    public ResponseEntity<StartConversationResponse> startOrResume(
        @PathVariable String slug,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody(required = false) StartConversationRequest request,
        HttpServletRequest httpRequest
    ) {
        var result = chatService.startOrResumeConversation(
            slug,
            principal != null ? principal.userId() : null,
            request != null ? request.guestName() : null,
            request != null ? request.guestPhone() : null,
            resolveClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(new StartConversationResponse(
            ChatConversationResponse.fromDomain(result.conversation()),
            result.visitorToken()
        ));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<List<ChatMessageResponse>> listMessages(
        @PathVariable String slug,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = HEADER_VISITOR_TOKEN, required = false) String visitorToken
    ) {
        var msgs = chatService.listMessages(
            slug, conversationId, principal != null ? principal.userId() : null, visitorToken
        ).stream().map(ChatMessageResponse::fromDomain).toList();
        return ResponseEntity.ok(msgs);
    }

    @PostMapping("/conversations/{conversationId}/messages")
    public ResponseEntity<ChatMessageResponse> sendMessage(
        @PathVariable String slug,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = HEADER_VISITOR_TOKEN, required = false) String visitorToken,
        @RequestBody SendChatMessageRequest request,
        HttpServletRequest httpRequest
    ) {
        var saved = chatService.sendCustomerMessage(
            slug,
            conversationId,
            principal != null ? principal.userId() : null,
            visitorToken,
            request != null ? request.body() : null,
            request != null ? request.attachments() : List.of(),
            resolveClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ChatMessageResponse.fromDomain(saved));
    }

    @PatchMapping("/conversations/{conversationId}/contact")
    public ResponseEntity<ChatConversationResponse> updateContact(
        @PathVariable String slug,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = HEADER_VISITOR_TOKEN, required = false) String visitorToken,
        @RequestBody UpdateGuestContactRequest request
    ) {
        var updated = chatService.updateGuestContact(
            slug,
            conversationId,
            principal != null ? principal.userId() : null,
            visitorToken,
            request != null ? request.guestName() : null,
            request != null ? request.guestPhone() : null
        );
        return ResponseEntity.ok(ChatConversationResponse.fromDomain(updated));
    }

    @PostMapping("/conversations/{conversationId}/handoff")
    public ResponseEntity<ChatConversationResponse> requestHandoff(
        @PathVariable String slug,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = HEADER_VISITOR_TOKEN, required = false) String visitorToken
    ) {
        var updated = chatService.requestHumanHandoff(
            slug, conversationId, principal != null ? principal.userId() : null, visitorToken
        );
        return ResponseEntity.ok(ChatConversationResponse.fromDomain(updated));
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadedSupportMedia> uploadMedia(
        @PathVariable String slug,
        @RequestParam("file") MultipartFile file,
        HttpServletRequest httpRequest
    ) throws IOException {
        UploadedSupportMedia media = chatService.uploadChatImage(
            slug,
            file != null ? file.getContentType() : null,
            file != null ? file.getBytes() : new byte[0],
            resolveClientIp(httpRequest)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(media);
    }

    @GetMapping(value = "/conversations/{conversationId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamConversation(
        @PathVariable String slug,
        @PathVariable UUID conversationId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestHeader(value = HEADER_VISITOR_TOKEN, required = false) String headerToken,
        @RequestParam(value = "visitorToken", required = false) String queryToken
    ) {
        String token = (headerToken != null && !headerToken.isBlank()) ? headerToken : queryToken;
        UUID authorizedId = chatService.resolveAuthorizedConversationId(
            slug, conversationId, principal != null ? principal.userId() : null, token
        );
        return sseRegistry.subscribeConversation(authorizedId);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
