package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class TooManyRequestsException extends DipXinhException {
    public TooManyRequestsException(String code, String message) {
        super(HttpStatus.TOO_MANY_REQUESTS, code, message);
    }
}
