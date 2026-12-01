package com.levi9.reddit.post.service;

import com.levi9.reddit.post.repository.CommunityPostBarrierRepository;
import com.levi9.reddit.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bulk removal of posts when their community is shut down. Unlike {@link PostCommandService}, this is not a user
 * action: community-service calls it over the private network and passes the acting admin's id explicitly.
 */
@Service
@RequiredArgsConstructor
public class PostRemovalService {
    private final PostRepository posts;
    private final CommunityPostBarrierRepository barriers;
    private final Clock clock;

    /**
     * Closes the community to new posts and soft-removes every still-visible one, in one transaction. The barrier
     * row lock is held until commit, so an in-flight creation either finishes before the removal or is rejected.
     * Calling this again is harmless.
     */
    @Transactional
    public void removeAllInCommunity(long communityId, long actorId) {
        Instant at = clock.instant();
        barriers.close(communityId, at, actorId);
        posts.removeAllInCommunity(communityId, at, actorId);
    }
}
