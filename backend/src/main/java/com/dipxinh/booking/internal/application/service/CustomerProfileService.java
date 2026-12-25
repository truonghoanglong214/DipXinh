package com.dipxinh.booking.internal.application.service;

import com.dipxinh.booking.internal.infrastructure.entity.CustomerProfileEntity;
import com.dipxinh.booking.internal.infrastructure.repository.SpringDataCustomerProfileRepository;
import com.dipxinh.booking.internal.web.dto.CustomerSummaryResponse;
import com.dipxinh.booking.internal.web.dto.UpdateCustomerRequest;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.util.PhoneNormalizer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class CustomerProfileService {

    private static final Set<String> VALID_RISK_FLAGS = Set.of("NONE", "VIP", "WATCHLIST", "BLACKLIST");

    private final TenantGuard tenantGuard;
    private final SpringDataCustomerProfileRepository customerRepo;
    private final RentalOrderSupport support;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CustomerProfileService(
        TenantGuard tenantGuard,
        SpringDataCustomerProfileRepository customerRepo,
        RentalOrderSupport support,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.customerRepo = customerRepo;
        this.support = support;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CustomerSummaryResponse> searchCustomers(UUID shopId, UUID actorUserId, String query) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        String q = query != null ? query.trim() : "";
        return customerRepo.searchByShopId(shopId, q).stream()
            .map(support::toCustomerSummary)
            .toList();
    }

    @Transactional
    public CustomerSummaryResponse updateCustomerProfile(
        UUID shopId, UUID customerId, UUID actorUserId, UpdateCustomerRequest request
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        if (!PhoneNormalizer.isValidVnPhone(request.contactPhone())) {
            throw new BusinessRuleException("INVALID_PHONE_NUMBER", "Số điện thoại không hợp lệ.");
        }
        String riskFlag = normalizeRiskFlag(request.riskFlag());
        String measurements = request.measurements() != null && !request.measurements().isBlank()
            ? validateMeasurementsJson(request.measurements())
            : null;

        CustomerProfileEntity customer = customerRepo.findById(customerId)
            .filter(c -> shopId.equals(c.getShopId()))
            .orElseThrow(() -> new ResourceNotFoundException("CUSTOMER_NOT_FOUND", "Không tìm thấy hồ sơ khách hàng"));

        customer.updateCrmProfile(
            request.contactName(), request.contactPhone(), request.contactEmail(),
            measurements, request.crmNotes(), riskFlag, Instant.now(clock)
        );
        return support.toCustomerSummary(customerRepo.save(customer));
    }

    private String normalizeRiskFlag(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NONE";
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_RISK_FLAGS.contains(normalized)) {
            throw new BusinessRuleException("INVALID_RISK_FLAG", "Nhãn khách hàng chỉ hỗ trợ NONE, VIP, WATCHLIST hoặc BLACKLIST.");
        }
        return normalized;
    }

    private String validateMeasurementsJson(String raw) {
        try {
            objectMapper.readTree(raw);
            return raw;
        } catch (Exception ex) {
            throw new BusinessRuleException("INVALID_JSON", "Số đo phải là chuỗi JSON hợp lệ.");
        }
    }
}
