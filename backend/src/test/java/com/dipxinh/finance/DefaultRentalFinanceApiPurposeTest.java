package com.dipxinh.finance;

import com.dipxinh.finance.internal.application.service.DefaultRentalFinanceApi;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

class DefaultRentalFinanceApiPurposeTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void recordsExplicitPurposeForAdvanceAndAdvanceRefund() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        EntityManager em = mock(EntityManager.class);
        UUID txId = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(UUID.class), any(), any())).thenReturn(txId);

        DefaultRentalFinanceApi api = new DefaultRentalFinanceApi(jdbc, em, Clock.fixed(NOW, ZoneOffset.UTC));
        UUID shopId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        api.recordAdvancePayment(shopId, orderId, new BigDecimal("300000.00"), "BANK_TRANSFER", "FT123", actorId, "k1");
        api.recordAdvanceRefund(shopId, orderId, new BigDecimal("300000.00"), "BANK_TRANSFER", actorId, "k2");

        var updateInvocations = mockingDetails(jdbc).getInvocations().stream()
            .filter(i -> i.getMethod().getName().equals("update"))
            .toList();
        assertEquals(2, updateInvocations.size());

        List<Object> allArgs = updateInvocations.stream()
            .flatMap(i -> Arrays.stream(i.getArguments()))
            .toList();
        for (var inv : updateInvocations) {
            String sql = (String) inv.getArgument(0);
            assertTrue(sql.contains("purpose"), "Expected INSERT to include purpose column: " + sql);
        }
        assertTrue(allArgs.contains("ADVANCE"));
        assertTrue(allArgs.contains("ADVANCE_REFUND"));
    }

    @Test
    void recordsExplicitPurposeForHandoverAndReturnSettlement() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        EntityManager em = mock(EntityManager.class);
        UUID accountId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        when(jdbc.query(anyString(), any(ResultSetExtractor.class), any(), any())).thenReturn(accountId);
        when(jdbc.queryForObject(anyString(), eq(UUID.class), any(), any())).thenReturn(txId);

        DefaultRentalFinanceApi api = new DefaultRentalFinanceApi(jdbc, em, Clock.fixed(NOW, ZoneOffset.UTC));
        UUID shopId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        api.recordHandoverCollection(
            shopId, orderId,
            new BigDecimal("700000.00"), new BigDecimal("1000000.00"),
            "CASH", actorId, "h1"
        );
        api.recordReturnSettlement(
            shopId, orderId,
            new BigDecimal("200000.00"), new BigDecimal("1000000.00"),
            BigDecimal.ZERO, new BigDecimal("200000.00"),
            "CASH", "BANK_TRANSFER", actorId, "r1"
        );
        api.recordReturnSettlement(
            shopId, orderId,
            BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("1000000.00"), BigDecimal.ZERO,
            "CASH", "CASH", actorId, "r2"
        );

        var updateInvocations = mockingDetails(jdbc).getInvocations().stream()
            .filter(i -> i.getMethod().getName().equals("update"))
            .toList();
        List<Object> allArgs = updateInvocations.stream()
            .flatMap(i -> Arrays.stream(i.getArguments()))
            .toList();

        assertTrue(allArgs.contains("RENTAL_BALANCE"));
        assertTrue(allArgs.contains("SECURITY_DEPOSIT"));
        assertTrue(allArgs.contains("EXTRA_CHARGE"));
        assertTrue(allArgs.contains("DEPOSIT_REFUND"));
        assertEquals(2L, updateInvocations.stream()
            .map(i -> (String) i.getArgument(0))
            .filter(s -> s.contains("UPDATE deposit_accounts"))
            .count());
    }
}
