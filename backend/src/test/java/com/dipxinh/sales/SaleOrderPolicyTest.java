package com.dipxinh.sales;

import com.dipxinh.sales.internal.domain.SaleOrderPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class SaleOrderPolicyTest {

    @Test
    void shouldApplyShippingFeeAndFreeShippingThreshold() {
        assertEquals(new BigDecimal("0.00"), SaleOrderPolicy.calculateShippingFee("IN_STORE", new BigDecimal("100000"), new BigDecimal("30000"), new BigDecimal("500000")));
        assertEquals(new BigDecimal("30000.00"), SaleOrderPolicy.calculateShippingFee("LOCAL_DELIVERY", new BigDecimal("499999"), new BigDecimal("30000"), new BigDecimal("500000")));
        assertEquals(new BigDecimal("0.00"), SaleOrderPolicy.calculateShippingFee("LOCAL_DELIVERY", new BigDecimal("500000"), new BigDecimal("30000"), new BigDecimal("500000")));
        assertEquals(new BigDecimal("0.00"), SaleOrderPolicy.calculateShippingFee("LOCAL_DELIVERY", new BigDecimal("200000"), new BigDecimal("-10000"), null));
    }

    @Test
    void shouldEnforceRefundCapWithinRemainingPaidAmount() {
        assertTrue(SaleOrderPolicy.isRefundWithinPaidAmount(new BigDecimal("500000"), BigDecimal.ZERO, new BigDecimal("500000")));
        assertTrue(SaleOrderPolicy.isRefundWithinPaidAmount(new BigDecimal("500000"), new BigDecimal("200000"), new BigDecimal("300000")));
        assertFalse(SaleOrderPolicy.isRefundWithinPaidAmount(new BigDecimal("500000"), new BigDecimal("200000"), new BigDecimal("300001")));
        assertFalse(SaleOrderPolicy.isRefundWithinPaidAmount(new BigDecimal("500000"), BigDecimal.ZERO, BigDecimal.ZERO));
        assertFalse(SaleOrderPolicy.isRefundWithinPaidAmount(new BigDecimal("500000"), BigDecimal.ZERO, new BigDecimal("-5")));
    }
}
