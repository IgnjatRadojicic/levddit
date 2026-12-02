package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostVote;
import com.levi9.reddit.post.entity.PostVoteId;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import com.levi9.reddit.post.service.PostVoteService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Milestones follow the number of likes, not the cached score. These tests need real commits (and Moto), so they are
 * deliberately not @Transactional and clean up their rows themselves.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PostMilestoneNotificationsIntegrationTests {
    private static final Actor AUTHOR = new Actor(5, "writer", false);
    private static final Actor VOTER = new Actor(6, "ana", false);

    @Autowired PostRepository posts;
    @Autowired PostVoteRepository votes;
    @Autowired PostVoteService voteService;
    @Autowired SqsClient sqs;
    @Autowired JsonMapper json;
    @Autowired TransactionTemplate transactions;
    @Value("${app.notifications.queue-name}") String queueName;

    private NotificationQueue queue;
    private final List<Long> createdPostIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        queue = new NotificationQueue(sqs, json, queueName);
        queue.clear();
    }

    @AfterEach
    void cleanUp() {
        votes.deleteAll(votes.findAll().stream()
                .filter(vote -> createdPostIds.contains(vote.getId().getPostId())).toList());
        posts.deleteAllById(createdPostIds);
        createdPostIds.clear();
    }

    @Test
    void firstLikePutsMilestoneOneOnTheQueue() {
        long postId = savePost();

        voteService.vote(postId, (short) 1, VOTER);

        JsonNode event = queue.await("POST_MILESTONE", "milestone", 1);
        assertThatCode(() -> UUID.fromString(event.path("eventId").asString())).doesNotThrowAnyException();
        assertThat(event.path("type").asString()).isEqualTo("POST_MILESTONE");
        assertThat(Instant.parse(event.path("occurredAt").asString())).isNotNull();
        JsonNode payload = event.path("payload");
        assertThat(payload.path("postId").asLong()).isEqualTo(postId);
        assertThat(payload.path("postAuthorId").asLong()).isEqualTo(5L);
        assertThat(payload.path("postTitle").asString()).isEqualTo("Title");
        assertThat(payload.path("milestone").asInt()).isEqualTo(1);
    }

    @Test
    void tenthLikePublishesEvenWhenDownvotesKeepTheScoreLow() {
        long postId = savePost();
        seedVotes(postId, 100L, 9, (short) 1);
        seedVotes(postId, 200L, 3, (short) -1); // score is 6, likes are 9

        voteService.vote(postId, (short) 1, VOTER);

        // Seeded rows bypass the service, so the cached score is still 1 while likes are 10 — the milestone is
        // about likes, not score.
        assertThat(posts.findById(postId).orElseThrow().getScore()).isEqualTo(1);
        JsonNode event = queue.await("POST_MILESTONE", "milestone", 10);
        assertThat(event.path("payload").path("postId").asLong()).isEqualTo(postId);
    }

    @Test
    void rolledBackVotePublishesNothing() {
        long postId = savePost();

        transactions.executeWithoutResult(status -> {
            voteService.vote(postId, (short) 1, VOTER);
            status.setRollbackOnly();
        });

        queue.assertNoneOfType("POST_MILESTONE", Duration.ofSeconds(2));
    }

    @Test
    void repeatedLikePublishesNothing() {
        long postId = savePost();
        voteService.vote(postId, (short) 1, VOTER);
        queue.await("POST_MILESTONE", "milestone", 1);

        voteService.vote(postId, (short) 1, VOTER);

        queue.assertNoneOfType("POST_MILESTONE", Duration.ofSeconds(2));
    }

    @Test
    void reCrossingAfterAnUnvotePublishesAgain() {
        long postId = savePost();
        voteService.vote(postId, (short) 1, VOTER);
        queue.await("POST_MILESTONE", "milestone", 1);

        voteService.unvote(postId, VOTER);
        voteService.vote(postId, (short) 1, VOTER);

        queue.await("POST_MILESTONE", "milestone", 1); // notification-service dedupes, not the producer
    }

    private long savePost() {
        long id = posts.save(new Post("Title", AUTHOR.id(), AUTHOR.username(), 100L, "java")).getId();
        createdPostIds.add(id);
        return id;
    }

    private void seedVotes(long postId, long firstUserId, int count, short value) {
        for (int i = 0; i < count; i++) {
            votes.save(new PostVote(new PostVoteId(postId, firstUserId + i), value));
        }
    }
}
