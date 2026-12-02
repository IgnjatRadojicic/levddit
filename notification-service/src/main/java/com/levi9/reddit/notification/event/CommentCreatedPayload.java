package com.levi9.reddit.notification.event;

import java.util.Objects;

/** Someone commented on a post. Field names are the contract with post-service. */
public record CommentCreatedPayload(Long postId, Long postAuthorId, String postTitle, Long commentId, Long actorId,
                                    String actorUsername) {
    public CommentCreatedPayload {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(postAuthorId, "postAuthorId");
        Objects.requireNonNull(postTitle, "postTitle");
        Objects.requireNonNull(commentId, "commentId");
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(actorUsername, "actorUsername");
    }
}
