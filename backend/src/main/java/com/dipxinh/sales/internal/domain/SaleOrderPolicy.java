package com.dipxinh.sales.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.util.Objects;

/**
 * Pure domain policy for retail sale shipping fees, refund caps, hold constants,
 * and public order code generation. Zero framework or persistence dependencies.
 */
public final class SaleOrderPolicy {

    public static final int SALE_HOLD_MINUTES = 30;
    public static final int MAX_PENDING_ORDERS_PER_PHONE = 2;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private SaleOrderPolicy() {}

    public static BigDecimal calculateShippingFee(
        String pickupMethod,
        BigDecimal subtotal,
        BigDecimal shopShippingFee,
        BigDecimal freeShippingThreshold
    ) {
        if (!"LOCAL_DELIVERY".equals(pickupMethod)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal safeSubtotal = Objects.requireNonNullElse(subtotal, BigDecimal.ZERO);
        if (freeShippingThreshold != null && safeSubtotal.compareTo(freeShippingThreshold) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal fee = Objects.requireNonNullElse(shopShippingFee, BigDecimal.ZERO);
        return fee.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    public static boolean isRefundWithinPaidAmount(BigDecimal paidAmount, BigDecimal alreadyRefunded, BigDecimal requestedRefund) {
        BigDecimal paid = Objects.requireNonNullElse(paidAmount, BigDecimal.ZERO);
        BigDecimal refunded = Objects.requireNonNullElse(alreadyRefunded, BigDecimal.ZERO);
        BigDecimal requested = Objects.requireNonNullElse(requestedRefund, BigDecimal.ZERO);
        if (requested.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        BigDecimal remaining = paid.subtract(refunded).max(BigDecimal.ZERO);
        return requested.compareTo(remaining) <= 0;
    }

    public static String generatePublicCode(SecureRandom random) {
        StringBuilder sb = new StringBuilder("DXM-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
