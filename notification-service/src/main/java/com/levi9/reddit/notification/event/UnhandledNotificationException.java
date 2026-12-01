package com.levi9.reddit.notification.event;

import java.util.UUID;

/**
 * A message of a type this service doesn't handle (yet). Thrown so the message is not confirmed and ends up in the
 * dead-letter queue: the email types wait there for #231, an unknown type for someone to look at.
 */
public class UnhandledNotificationException extends RuntimeException {
    public UnhandledNotificationException(UUID eventId, String type) {
        super("No handler for notification event " + eventId + " of type " + type);
    }
}
