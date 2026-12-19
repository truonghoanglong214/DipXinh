package com.dipxinh.support.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.support.internal.application.service.SupportTicketService;
import com.dipxinh.support.internal.domain.TicketPriority;
import com.dipxinh.support.internal.domain.TicketStatus;
import com.dipxinh.support.internal.web.dto.SupportWebDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/platform/support-tickets")
public class PlatformSupportTicketController {

    private final SupportTicketService ticketService;

    public PlatformSupportTicketController(SupportTicketService ticketService) {
        this.ticketService = ticketService;
    }

    @GetMapping
    public ResponseEntity<List<SupportTicketSummaryResponse>> listTickets(
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) TicketStatus status,
        @RequestParam(required = false) TicketPriority priority,
        @RequestParam(required = false) UUID shopId,
        @RequestParam(required = false) String q
    ) {
        var result = ticketService.listPlatformTickets(principal.userId(), status, priority, shopId, q).stream()
            .map(item -> SupportTicketSummaryResponse.from(item.ticket(), item.shopName(), item.shopSlug()))
            .toList();
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{ticketId}")
    public ResponseEntity<SupportTicketDetailResponse> getTicket(
        @PathVariable UUID ticketId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var detail = ticketService.getPlatformTicket(principal.userId(), ticketId);
        return ResponseEntity.ok(
            SupportTicketDetailResponse.from(detail.ticket(), detail.shopName(), detail.shopSlug(), detail.messages())
        );
    }

    @PostMapping("/{ticketId}/messages")
    public ResponseEntity<SupportTicketMessageResponse> addMessage(
        @PathVariable UUID ticketId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody AddPlatformTicketMessageRequest request
    ) {
        var message = ticketService.addPlatformMessage(
            principal.userId(),
            ticketId,
            request.body(),
            request.attachments(),
            request.isInternalNote()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(SupportTicketMessageResponse.fromDomain(message));
    }

    @PatchMapping("/{ticketId}/status")
    public ResponseEntity<SupportTicketSummaryResponse> updateStatus(
        @PathVariable UUID ticketId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestBody UpdateTicketStatusRequest request
    ) {
        var updated = ticketService.updatePlatformTicketStatus(
            principal.userId(),
            ticketId,
            request.status(),
            request.priority()
        );
        return ResponseEntity.ok(SupportTicketSummaryResponse.from(updated, null, null));
    }

    @PostMapping("/{ticketId}/retriage")
    public ResponseEntity<SupportTicketSummaryResponse> retriage(
        @PathVariable UUID ticketId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var updated = ticketService.retriageTicket(principal.userId(), ticketId);
        return ResponseEntity.ok(SupportTicketSummaryResponse.from(updated, null, null));
    }
}
