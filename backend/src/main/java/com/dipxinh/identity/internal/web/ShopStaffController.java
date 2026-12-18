package com.dipxinh.identity.internal.web;

import com.dipxinh.identity.internal.application.service.ShopStaffService;
import com.dipxinh.identity.internal.domain.ShopInvitation;
import com.dipxinh.identity.internal.security.UserPrincipal;
import com.dipxinh.identity.internal.web.dto.AcceptInvitationRequest;
import com.dipxinh.identity.internal.web.dto.CreateInvitationRequest;
import com.dipxinh.identity.internal.web.dto.MyShopResponse;
import com.dipxinh.identity.internal.web.dto.ShopInvitationResponse;
import com.dipxinh.identity.internal.web.dto.ShopMemberResponse;
import com.dipxinh.identity.internal.web.dto.UpdateMemberRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
public class ShopStaffController {

    private final ShopStaffService shopStaffService;

    public ShopStaffController(ShopStaffService shopStaffService) {
        this.shopStaffService = shopStaffService;
    }

    @GetMapping("/v1/shops/{shopId}/members")
    public ResponseEntity<List<ShopMemberResponse>> listMembers(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var response = shopStaffService.listMembers(shopId, principal.userId()).stream()
            .map(this::toMemberResponse)
            .toList();
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/v1/shops/{shopId}/members/{memberId}")
    public ResponseEntity<ShopMemberResponse> updateMember(
        @PathVariable UUID shopId,
        @PathVariable UUID memberId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody UpdateMemberRequest request
    ) {
        var updated = shopStaffService.updateMember(
            shopId,
            memberId,
            principal.userId(),
            request.status(),
            request.roleCode()
        );
        return ResponseEntity.ok(toMemberResponse(updated));
    }

    @GetMapping("/v1/shops/{shopId}/invitations")
    public ResponseEntity<List<ShopInvitationResponse>> listInvitations(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        var response = shopStaffService.listInvitations(shopId, principal.userId()).stream()
            .map(inv -> toInvitationResponse(inv, null))
            .toList();
        return ResponseEntity.ok(response);
    }

    @PostMapping("/v1/shops/{shopId}/invitations")
    public ResponseEntity<ShopInvitationResponse> createInvitation(
        @PathVariable UUID shopId,
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody CreateInvitationRequest request
    ) {
        var result = shopStaffService.createInvitation(
            shopId,
            principal.userId(),
            request.email(),
            request.roleCode()
        );
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(toInvitationResponse(result.invitation(), result.rawToken()));
    }

    @DeleteMapping("/v1/shops/{shopId}/invitations/{invitationId}")
    public ResponseEntity<Void> revokeInvitation(
        @PathVariable UUID shopId,
        @PathVariable UUID invitationId,
        @AuthenticationPrincipal UserPrincipal principal
    ) {
        shopStaffService.revokeInvitation(shopId, invitationId, principal.userId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/v1/invitations/accept")
    public ResponseEntity<MyShopResponse> acceptInvitation(
        @AuthenticationPrincipal UserPrincipal principal,
        @Valid @RequestBody AcceptInvitationRequest request
    ) {
        var result = shopStaffService.acceptInvitation(principal.userId(), request.token());
        var shop = result.shop();
        return ResponseEntity.ok(new MyShopResponse(
            shop.id(),
            shop.slug(),
            shop.name(),
            shop.status(),
            shop.ownerUserId(),
            result.roleCode(),
            null,
            shop.createdAt()
        ));
    }

    private ShopMemberResponse toMemberResponse(ShopStaffService.ShopMemberItem item) {
        return new ShopMemberResponse(
            item.id(),
            item.shopId(),
            item.userId(),
            item.email(),
            item.displayName(),
            item.roleCode(),
            item.roleDisplayName(),
            item.status(),
            item.joinedAt()
        );
    }

    private ShopInvitationResponse toInvitationResponse(ShopInvitation inv, String rawToken) {
        return new ShopInvitationResponse(
            inv.id(),
            inv.shopId(),
            inv.email(),
            inv.roleCode(),
            inv.status(),
            inv.expiresAt(),
            inv.acceptedAt(),
            inv.createdAt(),
            rawToken
        );
    }
}
