package com.dipxinh.identity.internal.application.exception;

import com.dipxinh.shared.exception.ConflictException;

public class SlugAlreadyExistsException extends ConflictException {
    public SlugAlreadyExistsException(String message) {
        super("SHOP_SLUG_ALREADY_EXISTS", message);
    }
}
