package com.levi9.reddit.post.client;

import java.util.List;
import java.util.Optional;

/**
 * What post-service needs to know from community-service. Communities and memberships live there; post-service
 * only asks, it never reads that data itself.
 *
 * <p>{@link HttpCommunityDirectory} calls community-service's {@code GET /internal/communities/{id}},
 * {@code GET /internal/communities/{id}/members/{userId}} and
 * {@code GET /internal/communities/members/{userId}/ids}.
 */
public interface CommunityDirectory {

    /**
     * The name of the community, if it exists and has not been shut down. Names never change, so a post keeps
     * the name it was given here.
     *
     * @return empty when the community is missing or shut down
     * @throws com.levi9.reddit.post.exception.CommunityServiceUnavailableException community-service did not answer
     */
    Optional<String> findActiveName(long communityId);

    /**
     * The user has joined the community.
     *
     * @throws com.levi9.reddit.post.exception.CommunityServiceUnavailableException community-service did not answer
     */
    boolean isMember(long communityId, long userId);

    /**
     * Ids of the active communities the user has joined, for the following feed. An empty list is a valid
     * answer (the user has joined none); an unanswered call is not, and throws
     * {@link com.levi9.reddit.post.exception.CommunityServiceUnavailableException}.
     */
    List<Long> joinedCommunityIds(long userId);
}
