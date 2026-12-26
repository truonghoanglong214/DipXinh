package com.dipxinh.booking.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Pure domain policy for rental pricing, advance deposits, late-return fees,
 * deposit settlement, cancellation eligibility, and public order codes.
 * Zero framework or persistence dependencies.
 */
public final class RentalPricingAndSettlementPolicy {

    public static final int HOLD_MINUTES = 15;
    public static final int MAX_PENDING_ORDERS_PER_PHONE = 2;
    public static final long FREE_CANCEL_HOURS_BEFORE_PICKUP = 48L;
    public static final BigDecimal ADVANCE_RATE = new BigDecimal("0.30");
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public record SettlementResult(
        BigDecimal depositRefunded,
        BigDecimal extraChargeCollected,
        BigDecimal extraChargeDue
    ) {}

    private RentalPricingAndSettlementPolicy() {}

    /**
     * 30% booking advance rounded to whole VND (scale 2 for DB storage consistency).
     */
    public static BigDecimal calculateAdvanceRequired(BigDecimal totalBill) {
        if (totalBill == null || totalBill.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return totalBill
            .multiply(ADVANCE_RATE)
            .setScale(0, RoundingMode.HALF_UP)
            .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Calculates late-return penalty after applying the shop's free grace window (default 60 minutes).
     * Any time past the grace window is billed in started 24-hour increments.
     */
    public static BigDecimal calculateSuggestedLateFee(
        Instant returnDueAt,
        Instant actualReturnAt,
        int graceMinutes,
        BigDecimal extraPerDayTotal
    ) {
        if (returnDueAt == null || actualReturnAt == null || extraPerDayTotal == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        long minutesLate = Duration.between(returnDueAt, actualReturnAt).toMinutes();
        if (minutesLate <= Math.max(0, graceMinutes)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        long billableMinutes = minutesLate - Math.max(0, graceMinutes);
        long lateDays = Math.max(1L, (billableMinutes + 1439L) / 1440L);
        return extraPerDayTotal.multiply(BigDecimal.valueOf(lateDays)).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * One-step deposit settlement (defaults to collecting 100% of any extra penalty immediately).
     */
    public static SettlementResult calculateSettlement(
        BigDecimal depositCollected,
        BigDecimal lateFee,
        BigDecimal damageFee
    ) {
        return calculateSettlement(depositCollected, lateFee, damageFee, null);
    }

    /**
     * Deposit settlement supporting partial immediate collection of penalties exceeding deposit.
     * Any unpaid balance is recorded as extraChargeDue (SETTLEMENT_PENDING).
     */
    public static SettlementResult calculateSettlement(
        BigDecimal depositCollected,
        BigDecimal lateFee,
        BigDecimal damageFee,
        BigDecimal extraChargePaidNow
    ) {
        BigDecimal deposit = Objects.requireNonNullElse(depositCollected, BigDecimal.ZERO);
        BigDecimal late = Objects.requireNonNullElse(lateFee, BigDecimal.ZERO);
        BigDecimal damage = Objects.requireNonNullElse(damageFee, BigDecimal.ZERO);
        BigDecimal totalPenalty = late.add(damage);
        BigDecimal refunded = deposit.subtract(totalPenalty).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalExtraRequired = totalPenalty.subtract(deposit).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal collected = extraChargePaidNow != null
            ? extraChargePaidNow.setScale(2, RoundingMode.HALF_UP)
            : totalExtraRequired;
        if (collected.compareTo(BigDecimal.ZERO) < 0 || collected.compareTo(totalExtraRequired) > 0) {
            throw new IllegalArgumentException("extraChargePaidNow must be between 0 and " + totalExtraRequired.toPlainString());
        }
        BigDecimal due = totalExtraRequired.subtract(collected).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        return new SettlementResult(refunded, collected, due);
    }

    /**
     * Free cancellation (advance refund eligible) if cancelled at least 48 hours before pickup.
     */
    public static boolean isFreeCancellationEligible(Instant pickupAt, Instant now) {
        if (pickupAt == null || now == null) {
            return false;
        }
        return Duration.between(now, pickupAt).toHours() >= FREE_CANCEL_HOURS_BEFORE_PICKUP;
    }

    public static String generatePublicCode(SecureRandom random) {
        StringBuilder sb = new StringBuilder("DXR-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
