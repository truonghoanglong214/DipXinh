package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.ShopMembershipRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.application.port.out.ShopRoleRepository;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.domain.ShopMembership;
import com.dipxinh.identity.internal.domain.ShopRole;
import com.dipxinh.identity.internal.domain.ShopStatus;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class DefaultTenantGuard implements TenantGuard {

    private final ShopRepository shopRepository;
    private final ShopMembershipRepository membershipRepository;
    private final ShopRoleRepository shopRoleRepository;
    private final AppUserRepository appUserRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final Set<String> platformAdminEmails;

    public DefaultTenantGuard(
        ShopRepository shopRepository,
        ShopMembershipRepository membershipRepository,
        ShopRoleRepository shopRoleRepository,
        AppUserRepository appUserRepository,
        ShopProvisioningPort shopProvisioningPort,
        @Value("${app.security.platform-admin-emails:admin@dipxinh.vn}") List<String> platformAdminEmails,
        @Value("${app.security.bootstrap-admin.email:}") String bootstrapAdminEmail
    ) {
        this.shopRepository = shopRepository;
        this.membershipRepository = membershipRepository;
        this.shopRoleRepository = shopRoleRepository;
        this.appUserRepository = appUserRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        Set<String> admins = platformAdminEmails.stream()
            .filter(email -> email != null && !email.isBlank())
            .map(email -> email.trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
        if (bootstrapAdminEmail != null && !bootstrapAdminEmail.isBlank()) {
            admins.add(bootstrapAdminEmail.trim().toLowerCase(Locale.ROOT));
        }
        this.platformAdminEmails = Set.copyOf(admins);
    }

    @Override
    @Transactional(readOnly = true)
    public ShopRoleCode requireRole(UUID shopId, UUID userId, ShopRoleCode minimumRole) {
        return verifyRole(shopId, userId, minimumRole, false, false);
    }

    @Override
    @Transactional(readOnly = true)
    public ShopRoleCode requireActiveSubscriptionForCreate(UUID shopId, UUID userId, ShopRoleCode minimumRole) {
        return verifyRole(shopId, userId, minimumRole, false, true);
    }

    @Override
    @Transactional(readOnly = true)
    public ShopRoleCode requireRoleAllowingSuspendedSettlement(UUID shopId, UUID userId, ShopRoleCode minimumRole) {
        return verifyRole(shopId, userId, minimumRole, true, false);
    }

    private ShopRoleCode verifyRole(
        UUID shopId,
        UUID userId,
        ShopRoleCode minimumRole,
        boolean allowSuspended,
        boolean requireWritableSubscription
    ) {
        AppUser user = appUserRepository.findById(userId)
            .orElseThrow(() -> new ForbiddenException("USER_NOT_ACTIVE", "Tài khoản không hợp lệ hoặc đã bị khóa"));
        if (!user.canLogin()) {
            throw new ForbiddenException("USER_NOT_ACTIVE", "Tài khoản đã bị khóa hoặc vô hiệu hóa");
        }

        Shop shop = shopRepository.findById(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        if (!allowSuspended && shop.status() == ShopStatus.SUSPENDED) {
            throw new ForbiddenException("SHOP_SUSPENDED", "Cửa hàng hiện đang bị tạm khóa");
        }

        if (requireWritableSubscription) {
            shopProvisioningPort.findShopQuota(shopId).ifPresent(quota -> {
                String subStatus = quota.status();
                if ("RESTRICTED".equalsIgnoreCase(subStatus) || "CANCELLED".equalsIgnoreCase(subStatus)) {
                    throw new ForbiddenException(
                        "SUBSCRIPTION_RESTRICTED",
                        "Gói dịch vụ của cửa hàng đã hết hạn. Vui lòng gia hạn để tiếp tục tạo mới."
                    );
                }
            });
        }

        ShopMembership membership = membershipRepository.findByShopIdAndUserId(shopId, userId)
            .filter(m -> "ACTIVE".equals(m.status()))
            .orElseThrow(() -> new ForbiddenException("SHOP_ACCESS_DENIED", "Bạn không có quyền truy cập cửa hàng này"));

        ShopRole role = shopRoleRepository.findById(membership.roleId())
            .orElseThrow(() -> new ForbiddenException("SHOP_ROLE_NOT_FOUND", "Không xác định được vai trò trong cửa hàng"));

        ShopRoleCode roleCode;
        try {
            roleCode = ShopRoleCode.valueOf(role.code());
        } catch (IllegalArgumentException ex) {
            throw new ForbiddenException("INVALID_SHOP_ROLE", "Vai trò cửa hàng không hợp lệ");
        }

        if (!roleCode.hasAtLeast(minimumRole)) {
            throw new ForbiddenException(
                "INSUFFICIENT_SHOP_ROLE",
                "Bạn cần quyền tối thiểu " + minimumRole.getDisplayName() + " để thực hiện thao tác này"
            );
        }

        return roleCode;
    }

    @Override
    @Transactional(readOnly = true)
    public void requirePlatformAdmin(UUID userId) {
        AppUser user = appUserRepository.findById(userId)
            .orElseThrow(() -> new ForbiddenException("PLATFORM_ADMIN_REQUIRED", "Chỉ Quản trị viên sàn mới có quyền truy cập"));

        if (!user.canLogin()) {
            throw new ForbiddenException("USER_NOT_ACTIVE", "Tài khoản đã bị khóa hoặc vô hiệu hóa");
        }

        String normalizedEmail = user.getEmail() != null ? user.getEmail().trim().toLowerCase(Locale.ROOT) : "";
        if (!platformAdminEmails.contains(normalizedEmail)) {
            throw new ForbiddenException("PLATFORM_ADMIN_REQUIRED", "Chỉ Quản trị viên sàn mới có quyền truy cập");
        }
    }
}
