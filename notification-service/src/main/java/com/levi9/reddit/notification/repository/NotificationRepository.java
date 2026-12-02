package com.levi9.reddit.notification.repository;

import com.levi9.reddit.notification.entity.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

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

    public List<StoredNotification> findPage(long userId, int page, int size, boolean unreadOnly) {
        return jdbc.sql("""
                        SELECT id, type, post_id, comment_id, post_title, actor_username, milestone, created_at,
                               read_at
                        FROM notifications
                        WHERE recipient_id = :userId AND (:unreadOnly = false OR read_at IS NULL)
                        ORDER BY created_at DESC, id DESC
                        LIMIT :size OFFSET :offset
                        """)
                .param("userId", userId)
                .param("unreadOnly", unreadOnly)
                .param("size", size)
                .param("offset", (long) page * size)
                .query((rs, rowNum) -> new StoredNotification(
                        rs.getLong("id"),
                        NotificationType.valueOf(rs.getString("type")),
                        rs.getLong("post_id"),
                        rs.getObject("comment_id", Long.class),
                        rs.getString("post_title"),
                        rs.getString("actor_username"),
                        rs.getObject("milestone", Integer.class),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("read_at", OffsetDateTime.class) != null))
                .list();
    }

    public long countForUser(long userId, boolean unreadOnly) {
        return jdbc.sql("""
                        SELECT count(*) FROM notifications
                        WHERE recipient_id = :userId AND (:unreadOnly = false OR read_at IS NULL)
                        """)
                .param("userId", userId)
                .param("unreadOnly", unreadOnly)
                .query(Long.class)
                .single();
    }

    public long countUnreadForUser(long userId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_id = :userId AND read_at IS NULL")
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    /** Updates only an owned row; matching an already-read row remains a successful idempotent operation. */
    public boolean markRead(long userId, long notificationId) {
        return jdbc.sql("""
                        UPDATE notifications SET read_at = COALESCE(read_at, now())
                        WHERE recipient_id = :userId AND id = :notificationId
                        """)
                .param("userId", userId)
                .param("notificationId", notificationId)
                .update() == 1;
    }

    public int markAllRead(long userId) {
        return jdbc.sql("""
                        UPDATE notifications SET read_at = now()
                        WHERE recipient_id = :userId AND read_at IS NULL
                        """)
                .param("userId", userId)
                .update();
    }

    public boolean preferenceEnabled(long userId, NotificationType type) {
        return jdbc.sql("""
                        SELECT enabled FROM notification_preferences WHERE user_id = :userId AND type = :type
                        """)
                .param("userId", userId)
                .param("type", type.name())
                .query(Boolean.class)
                .optional()
                .orElse(true);
    }

    public void savePreference(long userId, NotificationType type, boolean enabled) {
        jdbc.sql("""
                        INSERT INTO notification_preferences (user_id, type, enabled)
                        VALUES (:userId, :type, :enabled)
                        ON CONFLICT (user_id, type) DO UPDATE SET enabled = EXCLUDED.enabled
                        """)
                .param("userId", userId)
                .param("type", type.name())
                .param("enabled", enabled)
                .update();
    }

    // The Postgres driver binds OffsetDateTime to TIMESTAMPTZ directly; UTC keeps the stored instant unambiguous.
    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
