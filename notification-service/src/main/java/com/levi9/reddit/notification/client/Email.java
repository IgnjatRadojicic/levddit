package com.levi9.reddit.notification.client;

/** One finished email: subject, HTML body and the plain-text body shown by clients that don't render HTML. */
public record Email(String subject, String html, String text) {
}
