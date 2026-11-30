package com.levi9.reddit.community.client;

/**
 * What community-service needs from post-service. Posts and communities live in different databases, so shutting a
 * community down cannot delete its posts with a foreign key or a cascade: it has to ask post-service to do it.
 */
public interface PostServiceClient {

    /**
     * Soft-remove every still-visible post of the community.
     *
     * @param communityId the shut-down community's id
     * @param actorId     the admin who shut it down, recorded as the posts' {@code removed_by}
     */
    void removePosts(long communityId, long actorId);
}
