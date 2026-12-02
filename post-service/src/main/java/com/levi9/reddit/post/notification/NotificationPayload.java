package com.levi9.reddit.post.notification;

public sealed interface NotificationPayload permits
        NotificationPayload.CommentCreated,
        NotificationPayload.PostRemoved,
        NotificationPayload.CommentRemoved,
        NotificationPayload.PostMilestone {

    record CommentCreated(
            Long postId,
            Long postAuthorId,
            String postTitle,
            Long commentId,
            Long actorId,
            String actorUsername
    ) implements NotificationPayload {
    }

    record PostRemoved(
            Long postId,
            Long postAuthorId,
            String postTitle,
            Long removedBy
    ) implements NotificationPayload {
    }

    record CommentRemoved(
            Long postId,
            Long commentId,
            Long commentAuthorId,
            String postTitle,
            Long removedBy
    ) implements NotificationPayload {
    }

    record PostMilestone(
            Long postId,
            Long postAuthorId,
            String postTitle,
            int milestone
    ) implements NotificationPayload {
    }
}
