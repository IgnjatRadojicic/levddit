package com.levi9.reddit.post.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record NotificationEvent(
        UUID eventId,
        NotificationEventType type,
        Instant occurredAt,
        Map<String, Object> payload
) {
    public NotificationEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        payload = Map.copyOf(Objects.requireNonNull(payload, "payload"));
    }

    public static NotificationEvent create(NotificationEventType type, Map<String, Object> payload, Clock clock) {
        return new NotificationEvent(UUID.randomUUID(), type, Instant.now(clock), payload);
    }
}
