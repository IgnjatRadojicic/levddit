package com.levi9.reddit.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String username;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "first_name", nullable = false, length = 50)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 50)
    private String lastName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role = UserRole.USER;

    @Column(name = "is_banned", nullable = false)
    private boolean banned;

    @Column(name = "ban_reason", columnDefinition = "text")
    private String banReason;

    @Column(name = "banned_at")
    private Instant bannedAt;

    @Column(name = "banned_by")
    private Long bannedBy;

    @Column(name = "is_deleted", nullable = false)
    private boolean deleted;

    @Column(name = "is_verified", nullable = false)
    private boolean verified = true;

    @Column(name = "verification_code_hash", length = 60)
    private String verificationCodeHash;

    @Column(name = "verification_expires_at")
    private Instant verificationExpiresAt;

    @Column(name = "verification_attempts", nullable = false)
    private int verificationAttempts;

    @Column(name = "verification_welcome", nullable = false)
    private boolean verificationWelcome;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** Logins made before this get no more tokens (see {@code TokenClaims}). Null: never changed. */
    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    public User(String username, String email, String passwordHash, String firstName, String lastName) {
        this.username = Objects.requireNonNull(username, "username");
        if (username.codePointCount(0, username.length()) < 3) {
            throw new IllegalArgumentException("username must be at least 3 characters");
        }
        this.email = Objects.requireNonNull(email, "email");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.firstName = Objects.requireNonNull(firstName, "firstName");
        this.lastName = Objects.requireNonNull(lastName, "lastName");
    }

    public void updateProfile(String firstName, String lastName, String email) {
        if (firstName != null) {
            this.firstName = firstName;
        }
        if (lastName != null) {
            this.lastName = lastName;
        }
        if (email != null) {
            if (!email.equals(this.email)) {
                markEmailUnverified();
            }
            this.email = email;
        }
    }

    public void markEmailUnverified() {
        this.verified = false;
        this.verificationWelcome = false;
        clearVerificationCode();
    }

    public void issueVerificationCode(String codeHash, Instant expiresAt, boolean welcomeAfterVerification) {
        this.verified = false;
        this.verificationCodeHash = Objects.requireNonNull(codeHash, "codeHash");
        this.verificationExpiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.verificationAttempts = 0;
        this.verificationWelcome = welcomeAfterVerification;
    }

    public void recordFailedVerification() {
        this.verificationAttempts++;
        if (this.verificationAttempts >= 5) {
            clearVerificationCode();
        }
    }

    public void verifyEmail() {
        this.verified = true;
        clearVerificationCode();
        this.verificationWelcome = false;
    }

    public void expireVerificationCode() {
        clearVerificationCode();
    }

    private void clearVerificationCode() {
        this.verificationCodeHash = null;
        this.verificationExpiresAt = null;
        this.verificationAttempts = 0;
    }

    public void changePasswordHash(String passwordHash, Instant changedAt) {
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.passwordChangedAt = Objects.requireNonNull(changedAt, "changedAt");
    }

    /** Grants the admin role during protected admin creation or dev-account initialization. */
    public void grantAdmin() {
        this.role = UserRole.ADMIN;
    }

    public void delete() {
        this.deleted = true;
    }

    public void ban(Long adminId, String reason, Instant at) {
        Instant bannedAt = Objects.requireNonNull(at, "at");
        this.bannedBy = Objects.requireNonNull(adminId, "adminId");
        this.bannedAt = bannedAt;
        this.banReason = reason;
        this.banned = true;
    }

    public void unban() {
        this.banned = false;
        this.bannedBy = null;
        this.bannedAt = null;
        this.banReason = null;
    }
}
