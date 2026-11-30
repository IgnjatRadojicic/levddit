package com.levi9.reddit.post.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.levi9.reddit.post.repository.CommunityPostBarrierRepository;
import com.levi9.reddit.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PostRemovalServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final PostRepository posts = mock(PostRepository.class);
    private final CommunityPostBarrierRepository barriers = mock(CommunityPostBarrierRepository.class);
    private final PostRemovalService service = new PostRemovalService(
            posts, barriers, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void removeAllInCommunity_closesTheBarrierAndPassesTheSameTimeToTheBulkUpdate() {
        when(posts.removeAllInCommunity(7L, NOW, 42L)).thenReturn(2);

        service.removeAllInCommunity(7L, 42L);

        verify(barriers).close(7L, NOW, 42L);
        verify(posts).removeAllInCommunity(7L, NOW, 42L);
    }
}
