package com.levi9.reddit.notification.dto;

import java.time.Instant;

public record NotificationDTO(
        long id,
        String title,
        String description,
        Instant createdAt,
        boolean read,
        long postId) {
}
