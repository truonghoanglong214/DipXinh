package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends DipXinhException{
    public UnauthorizedException(String code, String message)
    {
        super(HttpStatus.UNAUTHORIZED, code, message);
    }
}
