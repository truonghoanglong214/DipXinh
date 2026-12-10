package com.dipxinh.identity.internal.application.exception;

import com.dipxinh.shared.exception.UnauthorizedException;

public class InvalidCredentialsException extends UnauthorizedException {

    public InvalidCredentialsException() {
        super("INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác.");
    }
}
