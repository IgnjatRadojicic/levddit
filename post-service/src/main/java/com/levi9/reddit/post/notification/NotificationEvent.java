package com.levi9.reddit.post.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record NotificationEvent(
        UUID eventId,
        NotificationEventType type,
        Instant occurredAt,
        NotificationPayload payload
) {
    public NotificationEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (!type.accepts(payload)) {
            throw new IllegalArgumentException("Payload does not match notification event type " + type);
        }
    }

    public static NotificationEvent create(
            UUID eventId,
            NotificationEventType type,
            NotificationPayload payload,
            Clock clock
    ) {
        return new NotificationEvent(eventId, type, Instant.now(clock), payload);
    }
}
