package com.dipxinh.shared;

import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.shared.money.MoneyUtils;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.SlidingWindowIpRateLimiter;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SharedUtilitiesTest {

    @Test
    void shouldEnforceSlidingWindowRateLimitAndResetAfterWindow() {
        SlidingWindowIpRateLimiter limiter = new SlidingWindowIpRateLimiter(2, Duration.ofMinutes(10));
        Instant t0 = Instant.parse("2026-12-25T10:00:00Z");

        assertDoesNotThrow(() -> limiter.enforce("1.2.3.4", t0, "RATE_LIMIT", "Too many"));
        assertDoesNotThrow(() -> limiter.enforce("1.2.3.4", t0.plusSeconds(60), "RATE_LIMIT", "Too many"));
        assertThrows(TooManyRequestsException.class,
            () -> limiter.enforce("1.2.3.4", t0.plusSeconds(120), "RATE_LIMIT", "Too many"));

        // Different IP is unaffected
        assertDoesNotThrow(() -> limiter.enforce("5.6.7.8", t0.plusSeconds(120), "RATE_LIMIT", "Too many"));

        // After first request ages out of 10-min window, slot opens again
        assertDoesNotThrow(() -> limiter.enforce("1.2.3.4", t0.plusSeconds(601), "RATE_LIMIT", "Too many"));
    }

    @Test
    void shouldNormalizeAndValidateVietnamesePhoneNumbers() {
        assertEquals("0909123456", PhoneNormalizer.normalize("+84 909-123-456"));
        assertEquals("0909123456", PhoneNormalizer.normalize("84909123456"));
        assertNull(PhoneNormalizer.normalize("   "));
        assertTrue(PhoneNormalizer.isValidVnPhone("+84 909 123 456"));
        assertFalse(PhoneNormalizer.isValidVnPhone("12345"));
    }

    @Test
    void shouldNormalizeVndMoneyValues() {
        assertEquals(new BigDecimal("150000"), MoneyUtils.vnd(150_000));
        assertEquals(new BigDecimal("0"), MoneyUtils.normalizeVnd(null));
        assertTrue(MoneyUtils.isPositive(new BigDecimal("1")));
        assertFalse(MoneyUtils.isPositive(BigDecimal.ZERO));
        assertTrue(MoneyUtils.isNonNegative(BigDecimal.ZERO));
    }
}
