package com.levi9.reddit.post.notification;

public enum NotificationEventType {
    COMMENT_CREATED(NotificationPayload.CommentCreated.class),
    POST_REMOVED(NotificationPayload.PostRemoved.class),
    COMMENT_REMOVED(NotificationPayload.CommentRemoved.class),
    POST_MILESTONE(NotificationPayload.PostMilestone.class);

    private final Class<? extends NotificationPayload> payloadType;

    NotificationEventType(Class<? extends NotificationPayload> payloadType) {
        this.payloadType = payloadType;
    }

    boolean accepts(NotificationPayload payload) {
        return payloadType.isInstance(payload);
    }
}
