package com.levi9.reddit.post.service;

import com.levi9.reddit.post.repository.PostRepository;
import java.time.Clock;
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
    private final Clock clock;

    /** Soft-removes every still-visible post of the community. Calling it again is harmless. */
    @Transactional
    public void removeAllInCommunity(long communityId, long actorId) {
        posts.removeAllInCommunity(communityId, clock.instant(), actorId);
    }
}
