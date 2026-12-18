package com.dipxinh.identity.internal.domain;

import java.time.Instant;
import java.util.UUID;

public final class AppUser {

    private final UUID id;
    private final String email;
    private final String passwordHash;
    private final String displayName;
    private final UserStatus status;
    private final Instant emailVerifiedAt;

    public AppUser(
        UUID id,
        String email,
        String passwordHash,
        String displayName,
        UserStatus status
    ) {
        this(id, email, passwordHash, displayName, status, null);
    }

    public AppUser(
        UUID id,
        String email,
        String passwordHash,
        String displayName,
        UserStatus status,
        Instant emailVerifiedAt
    ) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.status = status;
        this.emailVerifiedAt = emailVerifiedAt;
    }

    public boolean canLogin() {
        return status == UserStatus.ACTIVE;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }
}
