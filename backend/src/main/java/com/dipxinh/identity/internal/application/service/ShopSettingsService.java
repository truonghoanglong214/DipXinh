package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopSettingRepository;
import com.dipxinh.identity.internal.domain.ShopSettings;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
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
        Integer verificationHoldHours,
        Integer codConfirmationHours,
        Integer pickupNoShowHours,
        Integer saleReturnWindowDays,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold,
        Boolean aiStylistEnabled,
        String aiStylistPersona
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopSettingRepository shopSettingRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final ObjectMapper objectMapper;

    public ShopSettingsService(
        TenantGuard tenantGuard,
        ShopSettingRepository shopSettingRepository,
        ShopProvisioningPort shopProvisioningPort,
        ObjectMapper objectMapper
    ) {
        this.tenantGuard = tenantGuard;
        this.shopSettingRepository = shopSettingRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public ShopSettings getSettings(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        return shopSettingRepository.findByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_SETTINGS_NOT_FOUND", "Không tìm thấy cài đặt cửa hàng"));
    }

    @Transactional
    public ShopSettings updateSettings(UUID shopId, UUID actorUserId, UpdateShopSettingsCommand cmd) {
        ShopRoleCode actorRole = tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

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

        int verificationHoldHours = cmd.verificationHoldHours() != null
            ? cmd.verificationHoldHours()
            : current.verificationHoldHours();
        if (verificationHoldHours < 1 || verificationHoldHours > 72) {
            throw new BusinessRuleException("INVALID_VERIFICATION_HOLD_HOURS", "Thời hạn duyệt chứng từ chuyển khoản phải từ 1 đến 72 giờ");
        }

        int codConfirmationHours = cmd.codConfirmationHours() != null
            ? cmd.codConfirmationHours()
            : current.codConfirmationHours();
        if (codConfirmationHours < 1 || codConfirmationHours > 168) {
            throw new BusinessRuleException("INVALID_COD_CONFIRMATION_HOURS", "Thời hạn xác nhận đơn COD phải từ 1 đến 168 giờ");
        }

        int pickupNoShowHours = cmd.pickupNoShowHours() != null
            ? cmd.pickupNoShowHours()
            : current.pickupNoShowHours();
        if (pickupNoShowHours < 1 || pickupNoShowHours > 72) {
            throw new BusinessRuleException("INVALID_PICKUP_NO_SHOW_HOURS", "Ngưỡng cảnh báo không đến nhận đồ phải từ 1 đến 72 giờ");
        }

        int saleReturnWindowDays = cmd.saleReturnWindowDays() != null
            ? cmd.saleReturnWindowDays()
            : current.saleReturnWindowDays();
        if (saleReturnWindowDays < 0 || saleReturnWindowDays > 90) {
            throw new BusinessRuleException("INVALID_SALE_RETURN_WINDOW_DAYS", "Thời hạn đổi trả đơn bán phải từ 0 đến 90 ngày");
        }

        BigDecimal shippingFee = cmd.shippingFee() != null ? cmd.shippingFee() : current.shippingFee();
        if (shippingFee.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_SHIPPING_FEE", "Phí giao hàng không được âm");
        }

        BigDecimal freeShippingThreshold = cmd.freeShippingThreshold();
        if (freeShippingThreshold != null && freeShippingThreshold.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("INVALID_FREE_SHIPPING_THRESHOLD", "Ngưỡng miễn phí giao hàng không được âm");
        }

        String currency = cmd.currency() != null && !cmd.currency().isBlank() ? cmd.currency().trim().toUpperCase() : current.currency();
        if (currency.length() != 3) {
            throw new BusinessRuleException("INVALID_CURRENCY", "Mã tiền tệ phải gồm đúng 3 ký tự (VD: VND)");
        }

        String timeZone = cmd.timeZone() != null && !cmd.timeZone().isBlank() ? cmd.timeZone().trim() : current.timeZone();
        try {
            ZoneId.of(timeZone);
        } catch (Exception ex) {
            throw new BusinessRuleException("INVALID_TIME_ZONE", "Múi giờ không hợp lệ: " + timeZone);
        }

        String theme = cmd.storefrontTheme() != null && !cmd.storefrontTheme().isBlank()
            ? validateJsonString(cmd.storefrontTheme(), "storefrontTheme")
            : current.storefrontTheme();
        String businessHours = cmd.businessHours() != null && !cmd.businessHours().isBlank()
            ? validateJsonString(cmd.businessHours(), "businessHours")
            : current.businessHours();
        String bankAccountInfo = cmd.bankAccountInfo() != null && !cmd.bankAccountInfo().isBlank()
            ? validateJsonString(cmd.bankAccountInfo(), "bankAccountInfo")
            : current.bankAccountInfo();

        boolean bankChanged = cmd.bankAccountInfo() != null && !jsonEquals(current.bankAccountInfo(), bankAccountInfo);
        if (bankChanged && actorRole != ShopRoleCode.OWNER) {
            throw new ForbiddenException("OWNER_REQUIRED", "Chỉ Chủ cửa hàng mới được thay đổi thông tin tài khoản ngân hàng");
        }

        String aiStylistPersona = current.aiStylistPersona();
        if (cmd.aiStylistPersona() != null) {
            String trimmed = cmd.aiStylistPersona().trim();
            if (trimmed.length() > 1000) {
                throw new BusinessRuleException("INVALID_AI_PERSONA", "Hướng dẫn AI Stylist không được vượt quá 1000 ký tự");
            }
            aiStylistPersona = trimmed.isEmpty() ? null : trimmed;
        }

        ShopSettings updated = new ShopSettings(
            shopId,
            currency,
            timeZone,
            cmd.storeEnabled() != null ? cmd.storeEnabled() : current.storeEnabled(),
            theme,
            businessHours,
            bankAccountInfo,
            bufferHours,
            graceMinutes,
            verificationHoldHours,
            codConfirmationHours,
            pickupNoShowHours,
            saleReturnWindowDays,
            shippingFee,
            freeShippingThreshold,
            cmd.aiStylistEnabled() != null ? cmd.aiStylistEnabled() : current.aiStylistEnabled(),
            aiStylistPersona,
            current.aiMonthlyTurnLimit()
        );

        ShopSettings saved = shopSettingRepository.save(updated);
        if (bankChanged) {
            shopProvisioningPort.recordAuditLog(
                shopId,
                actorUserId,
                "SHOP_UPDATE_BANK_ACCOUNT",
                "SHOP_SETTINGS",
                shopId,
                Map.of("bankAccountInfo", current.bankAccountInfo() != null ? current.bankAccountInfo() : ""),
                Map.of("bankAccountInfo", bankAccountInfo != null ? bankAccountInfo : "")
            );
        }
        return saved;
    }

    private boolean jsonEquals(String a, String b) {
        if (Objects.equals(a, b)) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        try {
            JsonNode na = objectMapper.readTree(a);
            JsonNode nb = objectMapper.readTree(b);
            return na.equals(nb);
        } catch (Exception ex) {
            return a.trim().equals(b.trim());
        }
    }

    private String validateJsonString(String raw, String fieldName) {
        try {
            objectMapper.readTree(raw);
            return raw;
        } catch (Exception ex) {
            throw new BusinessRuleException("INVALID_JSON", "Trường " + fieldName + " phải là chuỗi JSON hợp lệ");
        }
    }

    @Transactional(readOnly = true)
    public ShopProvisioningPort.ShopQuotaInfo getSubscriptionQuota(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        return shopProvisioningPort.findShopQuota(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SUBSCRIPTION_NOT_FOUND", "Không tìm thấy gói dịch vụ của cửa hàng"));
    }
}
