package com.dipxinh.reporting.internal.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CashflowLedgerResponse(
    String fromDate,
    String toDate,
    int page,
    int size,
    long totalElements,
    int totalPages,
    BigDecimal totalIn,
    BigDecimal totalOut,
    BigDecimal netAmount,
    List<LedgerEntry> items
) {
    public record LedgerEntry(
        UUID id,
        Instant occurredAt,
        String orderType,
        UUID orderId,
        String orderCode,
        String customerName,
        String direction,
        String category,
        String method,
        BigDecimal amount,
        String externalReference
    ) {}
}
