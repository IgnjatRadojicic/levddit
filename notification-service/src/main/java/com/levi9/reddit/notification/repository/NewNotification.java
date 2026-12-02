package com.levi9.reddit.notification.repository;

import com.levi9.reddit.notification.entity.NotificationType;

import java.time.Instant;
import java.util.UUID;

/**
 * One row to insert into {@code notifications}. Build it with the factory for its type, which fills only the columns
 * that type uses; the others stay null. {@code createdAt} is when the event happened, not when it was processed.
 */
public record NewNotification(UUID eventId, long recipientId, NotificationType type, long postId, Long commentId,
                              String postTitle, String actorUsername, Integer milestone, Instant createdAt) {

    /** "actorUsername commented on postTitle". */
    public static NewNotification commentCreated(UUID eventId, long recipientId, long postId, long commentId,
                                                 String postTitle, String actorUsername, Instant createdAt) {
        return new NewNotification(eventId, recipientId, NotificationType.COMMENT_CREATED, postId, commentId,
                postTitle, actorUsername, null, createdAt);
    }

    /** "Your post postTitle was removed". */
    public static NewNotification postRemoved(UUID eventId, long recipientId, long postId, String postTitle,
                                              Instant createdAt) {
        return new NewNotification(eventId, recipientId, NotificationType.POST_REMOVED, postId, null,
                postTitle, null, null, createdAt);
    }

    /** "Your comment on postTitle was removed". */
    public static NewNotification commentRemoved(UUID eventId, long recipientId, long postId, long commentId,
                                                 String postTitle, Instant createdAt) {
        return new NewNotification(eventId, recipientId, NotificationType.COMMENT_REMOVED, postId, commentId,
                postTitle, null, null, createdAt);
    }

    /** "Your post postTitle reached milestone upvotes". */
    public static NewNotification postMilestone(UUID eventId, long recipientId, long postId, String postTitle,
                                                int milestone, Instant createdAt) {
        return new NewNotification(eventId, recipientId, NotificationType.POST_MILESTONE, postId, null,
                postTitle, null, milestone, createdAt);
    }
}
