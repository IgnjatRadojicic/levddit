package com.levi9.reddit.auth.notification;

/** A new account from public sign-up. notification-service sends the welcome email. */
public record UserRegisteredPayload(Long userId, String username) {
}
