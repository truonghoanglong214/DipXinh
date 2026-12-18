package com.dipxinh.inventory.internal.domain;

public enum RentalUnitCondition {
    READY,
    OUT,
    CLEANING,
    ALTERATION,
    MAINTENANCE,
    OUT_OF_SERVICE;

    public boolean countsAsMaintenance() {
        return this == MAINTENANCE || this == ALTERATION || this == OUT_OF_SERVICE;
    }
}
