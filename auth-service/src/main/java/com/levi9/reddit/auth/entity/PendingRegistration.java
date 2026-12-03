package com.levi9.reddit.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

/**
 * One submitted sign-up form, waiting for its email code. It becomes a {@link User} only when the code is entered in
 * the browser that submitted it (its session holds this row's id), so the password is already hashed here exactly as
 * {@code users} stores it.
 */
@Entity
@Table(name = "pending_registrations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PendingRegistration {
    public static final int MAX_ATTEMPTS = 5;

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

    @Column(name = "code_hash", length = 60)
    private String codeHash;

    @Column(name = "code_expires_at")
    private Instant codeExpiresAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public PendingRegistration(String username, String email, String passwordHash, String firstName, String lastName,
                               Instant expiresAt) {
        this.email = Objects.requireNonNull(email, "email");
        fill(username, passwordHash, firstName, lastName, expiresAt);
    }

    /** The same browser submitted the form again (a typo fixed, say): its newer answers replace its older ones. */
    public void replace(String username, String email, String passwordHash, String firstName, String lastName,
                        Instant expiresAt) {
        this.email = Objects.requireNonNull(email, "email");
        fill(username, passwordHash, firstName, lastName, expiresAt);
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean hasLiveCode(Instant now) {
        return codeHash != null && now.isBefore(codeExpiresAt);
    }

    public void issueCode(String codeHash, Instant codeExpiresAt) {
        this.codeHash = Objects.requireNonNull(codeHash, "codeHash");
        this.codeExpiresAt = Objects.requireNonNull(codeExpiresAt, "codeExpiresAt");
        this.attempts = 0;
    }

    /** A wrong code. The fifth one burns the code, so guessing needs a resend every five tries. */
    public void recordFailedAttempt() {
        this.attempts++;
        if (this.attempts >= MAX_ATTEMPTS) {
            expireCode();
        }
    }

    public void expireCode() {
        this.codeHash = null;
        this.codeExpiresAt = null;
        this.attempts = 0;
    }

    /** The account this sign-up becomes. Unverified accounts are never created from it: entering the code is the proof. */
    public User toUser() {
        return new User(username, email, passwordHash, firstName, lastName);
    }

    private void fill(String username, String passwordHash, String firstName, String lastName, Instant expiresAt) {
        this.username = Objects.requireNonNull(username, "username");
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.firstName = Objects.requireNonNull(firstName, "firstName");
        this.lastName = Objects.requireNonNull(lastName, "lastName");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        expireCode();
    }
}
