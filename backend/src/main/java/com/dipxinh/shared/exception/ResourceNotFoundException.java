package com.dipxinh.shared.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends DipXinhException{
    public ResourceNotFoundException(String code, String message)
    {
        super(HttpStatus.NOT_FOUND, code, message);
    }
}
