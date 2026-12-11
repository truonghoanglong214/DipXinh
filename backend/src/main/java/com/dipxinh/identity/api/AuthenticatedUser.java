package com.dipxinh.identity.api;

import java.security.Principal;
import java.util.UUID;

/**
 * Public representation of the authenticated user principal exposed by identity module.
 */
public interface AuthenticatedUser extends Principal {
    UUID userId();
    UUID sessionId();
    String email();
}
