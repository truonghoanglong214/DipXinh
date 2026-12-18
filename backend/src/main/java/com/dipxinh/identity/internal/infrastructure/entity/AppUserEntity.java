package com.dipxinh.identity.internal.infrastructure.entity;

import com.dipxinh.identity.internal.domain.UserStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "app_users")
public class AppUserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Column(name = "password_hash", nullable = false, columnDefinition = "text")
    private String passwordHash;

    @Column(name = "display_name", length = 160)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    protected AppUserEntity() {

    }

    public UUID getId() {
        return id;
    }

    public String getEmail()
    {
        return email;
    }

    public AppUserEntity(String email, String passwordHash, String displayName, UserStatus status, Instant emailVerifiedAt)
    {
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.status = status != null ? status : UserStatus.ACTIVE;
        this.emailVerifiedAt = emailVerifiedAt;
    }

    public void update(String displayName, UserStatus status, Instant emailVerifiedAt)
    {
        this.displayName = displayName;
        this.status = status;
        this.emailVerifiedAt = emailVerifiedAt;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }
    public String getDisplayName()
    {
        return displayName;
    }

    public String getPasswordHash()
    {
        return passwordHash;
    }

    public UserStatus getStatus()
    {
        return status;
    }

    public void updatePasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

}
