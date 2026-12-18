package com.dipxinh.shared.exception;

public class ExpiredHoldException extends BusinessRuleException {

    public ExpiredHoldException(String message) {
        super("HOLD_EXPIRED", message);
    }
}
