package com.levi9.reddit.notification.event;

import java.util.Objects;

/** A new account from public sign-up. Field names are the contract with auth-service. */
public record UserRegisteredPayload(Long userId, String username) {
    public UserRegisteredPayload {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(username, "username");
    }
}
