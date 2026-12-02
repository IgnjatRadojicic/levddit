package com.levi9.reddit.notification.repository;

import com.levi9.reddit.notification.entity.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * The writes and lookups the queue consumer needs, as plain SQL: it only inserts and asks yes/no questions, so it
 * never loads and changes objects. Each insert lets the database decide whether the row is new, which also holds
 * when two copies of one message are handled at the same moment. Runs in the caller's transaction.
 */
@Repository
@RequiredArgsConstructor
public class NotificationRepository {
    private final JdbcClient jdbc;

    /** Inserts the notification; false if a notification for this event already exists (a repeated delivery). */
    public boolean insertIfNew(NewNotification notification) {
        int inserted = jdbc.sql("""
                        INSERT INTO notifications (event_id, recipient_id, type, post_id, comment_id, post_title,
                                                   actor_username, milestone, created_at)
                        VALUES (:eventId, :recipientId, :type, :postId, :commentId, :postTitle,
                                :actorUsername, :milestone, :createdAt)
                        ON CONFLICT (event_id) DO NOTHING
                        """)
                .param("eventId", notification.eventId())
                .param("recipientId", notification.recipientId())
                .param("type", notification.type().name())
                .param("postId", notification.postId())
                .param("commentId", notification.commentId())
                .param("postTitle", notification.postTitle())
                .param("actorUsername", notification.actorUsername())
                .param("milestone", notification.milestone())
                .param("createdAt", utc(notification.createdAt()))
                .update();
        return inserted == 1;
    }

    /** Records that the post reached this milestone; false if it had reached it before. */
    public boolean recordMilestoneIfNew(long postId, int milestone, Instant reachedAt) {
        int inserted = jdbc.sql("""
                        INSERT INTO post_milestones (post_id, milestone, reached_at)
                        VALUES (:postId, :milestone, :reachedAt)
                        ON CONFLICT (post_id, milestone) DO NOTHING
                        """)
                .param("postId", postId)
                .param("milestone", milestone)
                .param("reachedAt", utc(reachedAt))
                .update();
        return inserted == 1;
    }

    /** Whether the user turned this type off. No row means on. */
    public boolean isTurnedOff(long userId, NotificationType type) {
        return jdbc.sql("""
                        SELECT NOT enabled FROM notification_preferences WHERE user_id = :userId AND type = :type
                        """)
                .param("userId", userId)
                .param("type", type.name())
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    // The Postgres driver binds OffsetDateTime to TIMESTAMPTZ directly; UTC keeps the stored instant unambiguous.
    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
