package com.dipxinh.booking;

import com.dipxinh.booking.internal.domain.RentalPricingAndSettlementPolicy;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class RentalPricingAndSettlementPolicyTest {

    @Test
    void shouldCalculate30PercentAdvanceRoundedToWholeVnd() {
        assertEquals(new BigDecimal("300000.00"), RentalPricingAndSettlementPolicy.calculateAdvanceRequired(new BigDecimal("1000000")));
        assertEquals(new BigDecimal("100000.00"), RentalPricingAndSettlementPolicy.calculateAdvanceRequired(new BigDecimal("333333")));
        assertEquals(new BigDecimal("0.00"), RentalPricingAndSettlementPolicy.calculateAdvanceRequired(BigDecimal.ZERO));
        assertEquals(new BigDecimal("0.00"), RentalPricingAndSettlementPolicy.calculateAdvanceRequired(null));
    }

    @Test
    void shouldRespect60MinuteGraceWindowForLateFees() {
        Instant due = Instant.parse("2026-12-25T10:00:00Z");
        BigDecimal extraPerDay = new BigDecimal("150000");

        assertEquals(new BigDecimal("0.00"), RentalPricingAndSettlementPolicy.calculateSuggestedLateFee(due, due, 60, extraPerDay));
        assertEquals(new BigDecimal("0.00"), RentalPricingAndSettlementPolicy.calculateSuggestedLateFee(due, due.plusSeconds(59 * 60), 60, extraPerDay));
        assertEquals(new BigDecimal("0.00"), RentalPricingAndSettlementPolicy.calculateSuggestedLateFee(due, due.plusSeconds(60 * 60), 60, extraPerDay));
        // 61 minutes late -> 1 billable minute past grace -> 1 late day
        assertEquals(new BigDecimal("150000.00"), RentalPricingAndSettlementPolicy.calculateSuggestedLateFee(due, due.plusSeconds(61 * 60), 60, extraPerDay));
        // 25 hours 1 minute late -> 24h01m past grace -> 2 late days
        assertEquals(new BigDecimal("300000.00"), RentalPricingAndSettlementPolicy.calculateSuggestedLateFee(due, due.plusSeconds((25 * 60 + 1) * 60), 60, extraPerDay));
    }

    @Test
    void shouldSettleDepositWithRefundOrExtraCharge() {
        var fullRefund = RentalPricingAndSettlementPolicy.calculateSettlement(new BigDecimal("500000"), BigDecimal.ZERO, BigDecimal.ZERO);
        assertEquals(new BigDecimal("500000.00"), fullRefund.depositRefunded());
        assertEquals(new BigDecimal("0.00"), fullRefund.extraChargeCollected());

        var partial = RentalPricingAndSettlementPolicy.calculateSettlement(new BigDecimal("500000"), new BigDecimal("100000"), new BigDecimal("150000"));
        assertEquals(new BigDecimal("250000.00"), partial.depositRefunded());
        assertEquals(new BigDecimal("0.00"), partial.extraChargeCollected());

        var overDeposit = RentalPricingAndSettlementPolicy.calculateSettlement(new BigDecimal("500000"), new BigDecimal("200000"), new BigDecimal("450000"));
        assertEquals(new BigDecimal("0.00"), overDeposit.depositRefunded());
        assertEquals(new BigDecimal("150000.00"), overDeposit.extraChargeCollected());
        assertEquals(new BigDecimal("0.00"), overDeposit.extraChargeDue());

        var partialDebt = RentalPricingAndSettlementPolicy.calculateSettlement(
            new BigDecimal("1000000"), BigDecimal.ZERO, new BigDecimal("5000000"), new BigDecimal("1000000")
        );
        assertEquals(new BigDecimal("0.00"), partialDebt.depositRefunded());
        assertEquals(new BigDecimal("1000000.00"), partialDebt.extraChargeCollected());
        assertEquals(new BigDecimal("3000000.00"), partialDebt.extraChargeDue());

        assertThrows(IllegalArgumentException.class, () ->
            RentalPricingAndSettlementPolicy.calculateSettlement(
                new BigDecimal("1000000"), BigDecimal.ZERO, new BigDecimal("2000000"), new BigDecimal("1500000")
            )
        );
    }

    @Test
    void shouldCheck48HourFreeCancellationBoundary() {
        Instant pickup = Instant.parse("2026-12-28T10:00:00Z");
        assertTrue(RentalPricingAndSettlementPolicy.isFreeCancellationEligible(pickup, pickup.minusSeconds(48 * 3600)));
        assertFalse(RentalPricingAndSettlementPolicy.isFreeCancellationEligible(pickup, pickup.minusSeconds(48 * 3600 - 1)));
    }
}
