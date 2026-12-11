package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopSettingRepository;
import com.dipxinh.identity.internal.domain.ShopSettings;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

@Service
public class ShopSettingsService {

    public record UpdateShopSettingsCommand(
        String currency,
        String timeZone,
        Boolean storeEnabled,
        String storefrontTheme,
        String businessHours,
        String bankAccountInfo,
        Integer postReturnBufferHours,
        Integer lateReturnGraceMinutes,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopSettingRepository shopSettingRepository;
    private final ShopProvisioningPort shopProvisioningPort;

    public ShopSettingsService(
        TenantGuard tenantGuard,
        ShopSettingRepository shopSettingRepository,
        ShopProvisioningPort shopProvisioningPort
    ) {
        this.tenantGuard = tenantGuard;
        this.shopSettingRepository = shopSettingRepository;
        this.shopProvisioningPort = shopProvisioningPort;
    }

    @Transactional(readOnly = true)
    public ShopSettings getSettings(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        return shopSettingRepository.findByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_SETTINGS_NOT_FOUND", "Không tìm thấy cài đặt cửa hàng"));
    }

    @Transactional
    public ShopSettings updateSettings(UUID shopId, UUID actorUserId, UpdateShopSettingsCommand cmd) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        ShopSettings current = shopSettingRepository.findByShopId(shopId)
            .orElseGet(() -> ShopSettings.defaultSettings(shopId));

        int bufferHours = cmd.postReturnBufferHours() != null
            ? cmd.postReturnBufferHours()
            : current.postReturnBufferHours();
        if (bufferHours < 0 || bufferHours > 168) {
            throw new BusinessRuleException("INVALID_BUFFER_HOURS", "Thời gian đệm giặt ủi phải từ 0 đến 168 giờ");
        }

        int graceMinutes = cmd.lateReturnGraceMinutes() != null
            ? cmd.lateReturnGraceMinutes()
            : current.lateReturnGraceMinutes();
        if (graceMinutes < 0 || graceMinutes > 720) {
            throw new BusinessRuleException("INVALID_GRACE_MINUTES", "Thời gian ân hạn trả trễ phải từ 0 đến 720 phút");
        }

        BigDecimal shippingFee = cmd.shippingFee() != null ? cmd.shippingFee() : current.shippingFee();
        if (shippingFee.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_SHIPPING_FEE", "Phí giao hàng không được âm");
        }

        BigDecimal freeShippingThreshold = cmd.freeShippingThreshold() != null
            ? cmd.freeShippingThreshold()
            : current.freeShippingThreshold();
        if (freeShippingThreshold != null && freeShippingThreshold.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_FREE_SHIPPING_THRESHOLD", "Ngưỡng miễn phí giao hàng không được âm");
        }

        ShopSettings updated = new ShopSettings(
            shopId,
            cmd.currency() != null && !cmd.currency().isBlank() ? cmd.currency().trim() : current.currency(),
            cmd.timeZone() != null && !cmd.timeZone().isBlank() ? cmd.timeZone().trim() : current.timeZone(),
            cmd.storeEnabled() != null ? cmd.storeEnabled() : current.storeEnabled(),
            cmd.storefrontTheme() != null && !cmd.storefrontTheme().isBlank() ? cmd.storefrontTheme() : current.storefrontTheme(),
            cmd.businessHours() != null && !cmd.businessHours().isBlank() ? cmd.businessHours() : current.businessHours(),
            cmd.bankAccountInfo() != null && !cmd.bankAccountInfo().isBlank() ? cmd.bankAccountInfo() : current.bankAccountInfo(),
            bufferHours,
            graceMinutes,
            shippingFee,
            freeShippingThreshold
        );

        return shopSettingRepository.save(updated);
    }

    @Transactional(readOnly = true)
    public ShopProvisioningPort.ShopQuotaInfo getSubscriptionQuota(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        return shopProvisioningPort.findShopQuota(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SUBSCRIPTION_NOT_FOUND", "Không tìm thấy gói dịch vụ của cửa hàng"));
    }
}
