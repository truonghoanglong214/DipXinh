package com.dipxinh.sales.internal.web.dto;

public record CancelSaleOrderRequest(
    String reason,
    String refundMethod,
    Boolean restock,
    Boolean overrideReturnWindow
) {
    public CancelSaleOrderRequest(String reason, String refundMethod) {
        this(reason, refundMethod, Boolean.TRUE, Boolean.FALSE);
    }
}
