package com.levi9.reddit.auth.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * One message on notification-service's queue. The envelope is the same for every event; the payload depends on
 * the type. Never carries an email address: notification-service looks the user up itself.
 */
public record NotificationEvent<P>(UUID eventId, NotificationEventType type, Instant occurredAt, P payload) {

    public static <P> NotificationEvent<P> of(NotificationEventType type, P payload, Clock clock) {
        return new NotificationEvent<>(UUID.randomUUID(), type, clock.instant(), payload);
    }
}
