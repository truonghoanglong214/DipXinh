package com.dipxinh.booking.internal.web.dto;

public record AccessoryCheckItem(
    String name,
    int qty,
    boolean handedOver,
    boolean returnedOk
) {}
