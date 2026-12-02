package com.levi9.reddit.notification.event;

import java.util.Objects;

/** An admin banned this user. Field names are the contract with auth-service. */
public record UserBannedPayload(Long userId, String username, String reason) {
    public UserBannedPayload {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(reason, "reason");
    }
}
