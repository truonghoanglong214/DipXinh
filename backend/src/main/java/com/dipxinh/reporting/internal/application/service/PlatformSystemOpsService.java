package com.dipxinh.reporting.internal.application.service;

import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.reporting.internal.application.port.out.PlatformReportingQueryPort;
import com.dipxinh.reporting.internal.web.dto.PlatformSystemDtos;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class PlatformSystemOpsService {

    private static final Set<String> VALID_OUTBOX_STATUSES = Set.of("ALL", "PENDING", "PROCESSING", "PUBLISHED", "FAILED");

    private final TenantGuard tenantGuard;
    private final PlatformReportingQueryPort queryPort;
    private final ObjectMapper objectMapper;

    public PlatformSystemOpsService(
        TenantGuard tenantGuard,
        PlatformReportingQueryPort queryPort,
        ObjectMapper objectMapper
    ) {
        this.tenantGuard = tenantGuard;
        this.queryPort = queryPort;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public PlatformSystemDtos.OutboxSummaryResponse getOutboxSummary(UUID actorUserId, String statusParam, int limit) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        String normalizedStatus = statusParam == null ? "ALL" : statusParam.trim().toUpperCase(Locale.ROOT);
        if (!VALID_OUTBOX_STATUSES.contains(normalizedStatus)) {
            throw new BusinessRuleException("INVALID_OUTBOX_STATUS", "Trạng thái outbox không hợp lệ");
        }
        var counts = queryPort.queryOutboxCounts();
        var items = queryPort.findOutboxEvents(normalizedStatus, safeLimit);
        return new PlatformSystemDtos.OutboxSummaryResponse(
            counts.pendingCount(), counts.processingCount(), counts.publishedCount(), counts.failedCount(), items
        );
    }

    @Transactional
    public void retryOutboxEvent(UUID eventId, UUID actorUserId) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        String currentStatus = queryPort.findOutboxStatus(eventId)
            .orElseThrow(() -> new ResourceNotFoundException("OUTBOX_EVENT_NOT_FOUND", "Không tìm thấy sự kiện outbox"));
        if (!"FAILED".equals(currentStatus)) {
            throw new BusinessRuleException("OUTBOX_NOT_FAILED", "Chỉ có thể thử lại sự kiện ở trạng thái FAILED");
        }
        queryPort.resetFailedOutboxEvent(eventId);
    }

    @Transactional
    public PlatformSystemDtos.SendTestEmailResponse sendTestEmail(UUID actorUserId, String toEmail) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        String normalizedEmail = toEmail == null ? "" : toEmail.trim();
        if (normalizedEmail.isEmpty()) {
            throw new BusinessRuleException("INVALID_EMAIL", "Địa chỉ email không được để trống");
        }

        UUID eventId = UUID.randomUUID();
        String payloadJson;
        String auditAfterJson;
        try {
            payloadJson = objectMapper.writeValueAsString(Map.of(
                "toEmail", normalizedEmail,
                "subject", "[DịpXinh] Kiểm tra cấu hình SMTP thành công",
                "htmlBody", "<div style=\"font-family:sans-serif;line-height:1.6\"><h3>Kiểm tra SMTP DịpXinh</h3><p>Hệ thống gửi email Outbox &amp; SMTP đang hoạt động bình thường.</p></div>",
                "textBody", "Kiem tra SMTP DipXinh: He thong gui email Outbox & SMTP dang hoat dong binh thuong."
            ));
            auditAfterJson = objectMapper.writeValueAsString(Map.of("toEmail", normalizedEmail, "outboxEventId", eventId.toString()));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize test email payload", ex);
        }
        queryPort.insertTestEmailOutboxAndAudit(eventId, actorUserId, payloadJson, auditAfterJson);
        return new PlatformSystemDtos.SendTestEmailResponse(eventId, normalizedEmail, "PENDING");
    }

    @Transactional(readOnly = true)
    public List<PlatformSystemDtos.AuditLogItem> getAuditLogs(UUID actorUserId, int limit) {
        tenantGuard.requirePlatformAdmin(actorUserId);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return queryPort.findAuditLogs(safeLimit);
    }
}
