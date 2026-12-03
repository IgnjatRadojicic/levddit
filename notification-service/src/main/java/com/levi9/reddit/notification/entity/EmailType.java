package com.levi9.reddit.notification.entity;

/** The emails notification-service sends, stored by name in {@code emails.type}. */
public enum EmailType {
    USER_BANNED,
    USER_REGISTERED,
    EMAIL_VERIFICATION,
    /** A sign-up's code, sent before the account exists: stored without a recipient. */
    REGISTRATION_VERIFICATION
}
