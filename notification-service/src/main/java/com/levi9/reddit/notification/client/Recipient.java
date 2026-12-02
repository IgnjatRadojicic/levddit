package com.levi9.reddit.notification.client;

/** Who an email goes to: the username for the greeting, and the address. */
public record Recipient(String username, String email) {
}
