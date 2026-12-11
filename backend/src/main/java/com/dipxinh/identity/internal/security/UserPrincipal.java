package com.dipxinh.identity.internal.security;

import com.dipxinh.identity.api.AuthenticatedUser;

import java.util.UUID;

public record UserPrincipal (
    UUID userId,
    UUID sessionId,
    String email
) implements AuthenticatedUser {
    @Override
    public String getName()
    {
        return userId.toString();
    }
}
