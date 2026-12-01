package com.levi9.reddit.auth.notification;

/** An admin banned this user. {@code reason} is the admin's text, shown in the ban email. */
public record UserBannedPayload(Long userId, String username, String reason) {
}
