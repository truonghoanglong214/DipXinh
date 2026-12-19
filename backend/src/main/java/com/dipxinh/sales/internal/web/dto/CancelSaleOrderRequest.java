package com.dipxinh.sales.internal.web.dto;

public record CancelSaleOrderRequest(
    String reason,
    String refundMethod
) {}
