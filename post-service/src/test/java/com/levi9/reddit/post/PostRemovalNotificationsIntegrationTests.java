package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.service.PostCommandService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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

/** Checks the SQS contract and transaction boundary using committed writes. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PostRemovalNotificationsIntegrationTests {
    private static final Actor AUTHOR = new Actor(7, "writer", false);
    private static final Actor ADMIN = new Actor(1, "admin", true);

    @Autowired PostRepository posts;
    @Autowired PostCommandService postService;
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
        posts.deleteAllById(createdPostIds);
    }

    @Test
    void committedAdminRemovalPublishesContractOnce() {
        long postId = savePost();

        postService.delete(postId, ADMIN);

        JsonNode event = queue.await("POST_REMOVED", "postId", postId);
        assertThatCode(() -> UUID.fromString(event.path("eventId").asString())).doesNotThrowAnyException();
        assertThat(Instant.parse(event.path("occurredAt").asString())).isNotNull();
        JsonNode payload = event.path("payload");
        assertThat(payload.path("postId").asLong()).isEqualTo(postId);
        assertThat(payload.path("postAuthorId").asLong()).isEqualTo(AUTHOR.id());
        assertThat(payload.path("postTitle").asString()).isEqualTo("Title");
        assertThat(payload.path("removedBy").asLong()).isEqualTo(ADMIN.id());

        postService.delete(postId, ADMIN);
        queue.assertNone("POST_REMOVED", "postId", postId, Duration.ofSeconds(2));
    }

    @Test
    void authorRemovalPublishesNothing() {
        long postId = savePost();
        postService.delete(postId, AUTHOR);

        queue.assertNone("POST_REMOVED", "postId", postId, Duration.ofSeconds(2));
    }

    @Test
    void rolledBackRemovalPublishesNothing() {
        long postId = savePost();
        transactions.executeWithoutResult(status -> {
            postService.delete(postId, ADMIN);
            status.setRollbackOnly();
        });

        assertThat(posts.findById(postId).orElseThrow().isRemoved()).isFalse();
        queue.assertNone("POST_REMOVED", "postId", postId, Duration.ofSeconds(2));
    }

    @Test
    void concurrentAdminRemovalsPublishOnlyOneEvent() throws Exception {
        long postId = savePost();
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                postService.delete(postId, ADMIN);
                return null;
            });
            var second = executor.submit(() -> {
                start.await();
                postService.delete(postId, ADMIN);
                return null;
            });
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }

        String queueUrl = sqs.getQueueUrl(request -> request.queueName(queueName)).queueUrl();
        var messages = sqs.receiveMessage(request -> request.queueUrl(queueUrl)
                .maxNumberOfMessages(10).waitTimeSeconds(2)).messages();
        assertThat(messages).hasSize(1);
        assertThat(json.readTree(messages.getFirst().body()).path("payload").path("postId").asLong())
                .isEqualTo(postId);
        sqs.deleteMessage(request -> request.queueUrl(queueUrl).receiptHandle(messages.getFirst().receiptHandle()));
        queue.assertNone("POST_REMOVED", "postId", postId, Duration.ofSeconds(2));
    }

    private long savePost() {
        long id = posts.save(new Post("Title", AUTHOR.id(), AUTHOR.username(), 100L, "java")).getId();
        createdPostIds.add(id);
        return id;
    }
}
