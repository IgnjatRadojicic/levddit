package com.levi9.reddit.notification.event;

import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The envelope every producer sends. {@code type} stays a string so an unknown type still parses and is rejected
 * with a clear error; {@code payload} stays raw JSON until the type says which record it becomes.
 */
public record NotificationMessage(UUID eventId, String type, Instant occurredAt, JsonNode payload) {
    public NotificationMessage {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(payload, "payload");
    }
}
