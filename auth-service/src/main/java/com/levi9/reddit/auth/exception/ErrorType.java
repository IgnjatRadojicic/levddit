package com.levi9.reddit.auth.exception;

/**
 * Stable error codes sent to clients as the {@code errorType} problem-detail extension.
 * Part of the API contract: renaming a value is a breaking change for the frontend.
 */
public enum ErrorType {
    INVALID_CREDENTIALS,
    USERNAME_TAKEN,
    /** Email conflict during self-service or admin profile editing. Public registration never sends it. */
    EMAIL_TAKEN,
    /** Register failed for a reason that must not be named, e.g. a taken email. Never "email taken". */
    REGISTRATION_FAILED,
    /** Too many login or register attempts from one client IP. The {@code Retry-After} header says when to retry. */
    RATE_LIMITED,
    USER_BANNED,
    USER_NOT_FOUND,
    /** Internal lookup only: the pending sign-up was confirmed, replaced or ran out. */
    REGISTRATION_NOT_FOUND,
    ACCOUNT_DELETION_FORBIDDEN,
    /** Admins cannot be banned, including by themselves. */
    ADMIN_BAN_FORBIDDEN,
    USER_ALREADY_BANNED,
    USER_NOT_BANNED
}
