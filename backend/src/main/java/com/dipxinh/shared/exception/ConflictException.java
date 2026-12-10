package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class ConflictException extends DipXinhException{
    public ConflictException(String code, String message)
    {
        super(HttpStatus.CONFLICT, code, message);
    }
}
