package com.levi9.reddit.notification.event;

import java.util.Objects;

/** A post's likes crossed an upvote milestone (likes, not score). Field names are the contract with post-service. */
public record PostMilestonePayload(Long postId, Long postAuthorId, String postTitle, Integer milestone) {
    public PostMilestonePayload {
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(postAuthorId, "postAuthorId");
        Objects.requireNonNull(postTitle, "postTitle");
        Objects.requireNonNull(milestone, "milestone");
    }
}
