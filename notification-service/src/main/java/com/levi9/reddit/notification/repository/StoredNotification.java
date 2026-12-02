package com.levi9.reddit.notification.repository;

import com.levi9.reddit.notification.entity.NotificationType;
import java.time.Instant;

public record StoredNotification(
        long id,
        NotificationType type,
        long postId,
        Long commentId,
        String postTitle,
        String actorUsername,
        Integer milestone,
        Instant createdAt,
        boolean read) {
}
