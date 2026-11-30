package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.levi9.reddit.post.dto.CreatePostDTO;
import com.levi9.reddit.post.dto.PostDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.exception.CommunityUnavailableException;
import com.levi9.reddit.post.repository.CommunityPostBarrierRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.service.PostCommandService;
import com.levi9.reddit.post.service.PostRemovalService;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

/**
 * The shutdown/create interleaving that used to leave a visible post: a create passes the community checks, then
 * shutdown removes the community's posts, then the create tries to write. Real Postgres, no test transaction — the
 * lock and the committed rows can only be exercised when each call commits on its own.
 *
 * <p>No bean overrides here: the shared fake community-service is gated instead, so all full-context tests reuse one
 * Spring context and one pair of containers.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CommunityShutdownRaceIntegrationTests {

    private static final long COMMUNITY = 123L;
    private static final long ADMIN = 42L;
    private static final Actor AUTHOR = new Actor(5, "marko", false);

    @Autowired
    private PostCommandService postCommandService;

    @Autowired
    private PostRemovalService postRemovalService;

    @Autowired
    private PostRepository posts;

    @Autowired
    private CommunityPostBarrierRepository barriers;

    private final CountDownLatch checksPassed = new CountDownLatch(1);
    private final CountDownLatch releaseCreate = new CountDownLatch(1);

    @AfterEach
    void cleanUp() {
        releaseCreate.countDown();
        TestcontainersConfiguration.clearMembershipBlock();
        posts.deleteAll();
        barriers.deleteAll();
    }

    @Test
    void createThatPassedChecksBeforeShutdownIsRejectedByTheBarrier() throws Exception {
        // The create will report its membership check as passed, then park before reaching the write transaction.
        TestcontainersConfiguration.blockMembershipCheck(COMMUNITY, checksPassed, releaseCreate);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<PostDTO> create = pool.submit(() -> postCommandService.create(
                    new CreatePostDTO("Race", "Body", COMMUNITY), List.of(), AUTHOR));

            assertThat(checksPassed.await(10, TimeUnit.SECONDS)).isTrue();

            // Shutdown closes the barrier and bulk-removes in one committed transaction.
            postRemovalService.removeAllInCommunity(COMMUNITY, ADMIN);
            releaseCreate.countDown();

            assertThatThrownBy(() -> create.get(10, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(CommunityUnavailableException.class);

            assertThat(barriers.findById(COMMUNITY).orElseThrow().isClosed()).isTrue();
            assertThat(posts.findByCommunityIdAndRemovedAtIsNull(COMMUNITY, PageRequest.of(0, 20))
                    .getTotalElements()).isZero();
        } finally {
            releaseCreate.countDown();
            TestcontainersConfiguration.clearMembershipBlock();
            pool.shutdownNow();
        }
    }
}
