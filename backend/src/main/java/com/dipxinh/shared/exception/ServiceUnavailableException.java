package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class ServiceUnavailableException extends DipXinhException {
    public ServiceUnavailableException(String code, String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, code, message);
    }
}
