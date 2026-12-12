package com.dipxinh.sales.internal.web.dto;

public record ConfirmSalePaymentRequest(
    String paymentMethod,
    String transferProofRef
) {}
