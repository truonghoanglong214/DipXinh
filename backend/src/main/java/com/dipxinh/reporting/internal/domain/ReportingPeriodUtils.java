package com.dipxinh.reporting.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * Pure domain helpers for reporting period alignment, deltas, and decimal rounding.
 */
public final class ReportingPeriodUtils {

    private ReportingPeriodUtils() {}

    public static LocalDate alignBucket(LocalDate date, String granularity) {
        return switch (granularity) {
            case "WEEK" -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case "MONTH" -> date.withDayOfMonth(1);
            default -> date;
        };
    }

    public static LocalDate stepBucket(LocalDate bucket, String granularity) {
        return switch (granularity) {
            case "WEEK" -> bucket.plusWeeks(1);
            case "MONTH" -> bucket.plusMonths(1);
            default -> bucket.plusDays(1);
        };
    }

    public static BigDecimal computeDeltaPercent(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return current.subtract(previous)
            .multiply(BigDecimal.valueOf(100))
            .divide(previous, 1, RoundingMode.HALF_UP);
    }

    public static BigDecimal computeDeltaPercent(long current, long previous) {
        if (previous <= 0) {
            return null;
        }
        return BigDecimal.valueOf(current - previous)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(previous), 1, RoundingMode.HALF_UP);
    }

    public static BigDecimal scale2(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
