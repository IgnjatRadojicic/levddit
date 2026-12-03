package com.levi9.reddit.auth.notification;

/** The events auth-service reports. Written to the JSON as the plain name, e.g. "USER_BANNED". */
public enum NotificationEventType {
    USER_REGISTERED,
    USER_BANNED,
    /** A changed address of an existing account. */
    EMAIL_VERIFICATION,
    /** A public sign-up's code. There is no user yet: notification-service looks the pending registration up. */
    REGISTRATION_VERIFICATION
}
