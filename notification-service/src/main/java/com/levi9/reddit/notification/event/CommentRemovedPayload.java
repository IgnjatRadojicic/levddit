package com.levi9.reddit.notification.event;

import java.util.Objects;

/** Someone other than the author removed a comment. Field names are the contract with post-service. */
public record CommentRemovedPayload(Long postId, Long commentId, Long commentAuthorId, String postTitle,
                                    Long removedBy) {
    public CommentRemovedPayload {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(commentId, "commentId");
        Objects.requireNonNull(commentAuthorId, "commentAuthorId");
        Objects.requireNonNull(postTitle, "postTitle");
        Objects.requireNonNull(removedBy, "removedBy");
    }
}
