package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends DipXinhException{
    public ForbiddenException(String code, String message)
    {
        super(HttpStatus.FORBIDDEN, code, message);
    }
}
