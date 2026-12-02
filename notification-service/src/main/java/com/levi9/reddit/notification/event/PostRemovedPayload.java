package com.levi9.reddit.notification.event;

import java.util.Objects;

/** Someone other than the author removed a post. Field names are the contract with post-service. */
public record PostRemovedPayload(Long postId, Long postAuthorId, String postTitle, Long removedBy) {
    public PostRemovedPayload {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(postAuthorId, "postAuthorId");
        Objects.requireNonNull(postTitle, "postTitle");
        Objects.requireNonNull(removedBy, "removedBy");
    }
}
