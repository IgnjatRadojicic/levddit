package com.levi9.reddit.auth.notification;

/** The events auth-service reports. Written to the JSON as the plain name, e.g. "USER_BANNED". */
public enum NotificationEventType {
    USER_REGISTERED,
    USER_BANNED,
    EMAIL_VERIFICATION
}
