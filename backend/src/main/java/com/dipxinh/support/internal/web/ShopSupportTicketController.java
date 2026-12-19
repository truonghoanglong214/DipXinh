package com.dipxinh.support.internal.web;

import com.dipxinh.identity.api.AuthenticatedUser;
import com.dipxinh.support.internal.application.dto.AiClientDtos.UploadedSupportMedia;
import com.dipxinh.support.internal.application.service.SupportTicketService;
import com.dipxinh.support.internal.domain.TicketStatus;
import com.dipxinh.support.internal.web.dto.SupportWebDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/shops/{shopId}/support-tickets")
public class ShopSupportTicketController {

    private final SupportTicketService ticketService;

    public ShopSupportTicketController(SupportTicketService ticketService) {
        this.ticketService = ticketService;
    }

    @GetMapping
    public ResponseEntity<List<SupportTicketSummaryResponse>> listTickets(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam(required = false) TicketStatus status
    ) {
        var result = ticketService.listShopTickets(shopId, principal.userId(), status).stream()
            .map(item -> SupportTicketSummaryResponse.from(item.ticket(), item.shopName(), item.shopSlug()))
            .toList();
        return ResponseEntity.ok(result);
    }

    @PostMapping
    public ResponseEntity<SupportTicketDetailResponse> createTicket(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody CreateTicketRequest request
    ) {
        var detail = ticketService.createShopTicket(
            shopId,
            principal.userId(),
            new SupportTicketService.CreateTicketCommand(
                request.category(),
                request.priority(),
                request.subject(),
                request.description(),
                request.pageUrl(),
                request.attachments()
            )
        );
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(SupportTicketDetailResponse.from(detail.ticket(), detail.shopName(), detail.shopSlug(), detail.messages()));
    }

    @GetMapping("/{ticketId}")
    public ResponseEntity<SupportTicketDetailResponse> getTicket(
        @PathVariable UUID shopId,
        @PathVariable UUID ticketId,
        @AuthenticationPrincipal AuthenticatedUser principal
    ) {
        var detail = ticketService.getShopTicket(shopId, principal.userId(), ticketId);
        return ResponseEntity.ok(
            SupportTicketDetailResponse.from(detail.ticket(), detail.shopName(), detail.shopSlug(), detail.messages())
        );
    }

    @PostMapping("/{ticketId}/messages")
    public ResponseEntity<SupportTicketMessageResponse> addMessage(
        @PathVariable UUID shopId,
        @PathVariable UUID ticketId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @Valid @RequestBody AddShopTicketMessageRequest request
    ) {
        var message = ticketService.addShopMessage(shopId, principal.userId(), ticketId, request.body(), request.attachments());
        return ResponseEntity.status(HttpStatus.CREATED).body(SupportTicketMessageResponse.fromDomain(message));
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadedSupportMedia> uploadMedia(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal AuthenticatedUser principal,
        @RequestParam("file") MultipartFile file
    ) throws IOException {
        UploadedSupportMedia media = ticketService.uploadSupportMedia(
            shopId,
            principal.userId(),
            file != null ? file.getContentType() : null,
            file != null ? file.getBytes() : new byte[0]
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(media);
    }
}
