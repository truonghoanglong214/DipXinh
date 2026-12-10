package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class BusinessRuleException extends DipXinhException {
    public BusinessRuleException(String code, String message) {
        super(HttpStatus.BAD_REQUEST, code, message);
    }
}
