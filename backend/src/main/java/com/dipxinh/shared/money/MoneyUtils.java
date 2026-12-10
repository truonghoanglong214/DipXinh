package com.dipxinh.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class MoneyUtils {

    public static final String DEFAULT_CURRENCY = "VND";
    public static final int VND_SCALE = 0;

    private MoneyUtils() {}

    public static BigDecimal vnd(long amount) {
        return BigDecimal.valueOf(amount).setScale(VND_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal normalizeVnd(BigDecimal amount) {
        if (amount == null) {
            return BigDecimal.ZERO.setScale(VND_SCALE, RoundingMode.HALF_UP);
        }
        return amount.setScale(VND_SCALE, RoundingMode.HALF_UP);
    }

    public static boolean isPositive(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) > 0;
    }

    public static boolean isNonNegative(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) >= 0;
    }
}
