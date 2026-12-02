package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreateCommentDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.service.CommentCommandService;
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
 * The events reach the queue only when the comment write commits, with the field names notification-service reads.
 * These tests need real commits, so they are deliberately not @Transactional and clean up their rows themselves.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CommentNotificationsIntegrationTests {
    private static final Actor AUTHOR = new Actor(7, "writer", false);
    private static final Actor COMMENTER = new Actor(42, "marko", false);
    private static final Actor ADMIN = new Actor(1, "admin", true);

    @Autowired PostRepository posts;
    @Autowired CommentRepository comments;
    @Autowired CommentCommandService commentService;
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
        comments.deleteAll(comments.findAll().stream()
                .filter(comment -> createdPostIds.contains(comment.getPostId())).toList());
        posts.deleteAllById(createdPostIds);
        createdPostIds.clear();
    }

    @Test
    void committedCreatePutsCommentCreatedOnTheQueue() {
        long postId = savePost();
        CommentDTO created = commentService.create(postId, new CreateCommentDTO("Hello"), COMMENTER);

        JsonNode event = queue.await("COMMENT_CREATED", created.id());

        assertThatCode(() -> UUID.fromString(event.path("eventId").asString())).doesNotThrowAnyException();
        assertThat(event.path("type").asString()).isEqualTo("COMMENT_CREATED");
        assertThat(Instant.parse(event.path("occurredAt").asString())).isNotNull();
        JsonNode payload = event.path("payload");
        assertThat(payload.path("postId").asLong()).isEqualTo(postId);
        assertThat(payload.path("postAuthorId").asLong()).isEqualTo(7L);
        assertThat(payload.path("postTitle").asString()).isEqualTo("Title");
        assertThat(payload.path("commentId").asLong()).isEqualTo(created.id());
        assertThat(payload.path("actorId").asLong()).isEqualTo(42L);
        assertThat(payload.path("actorUsername").asString()).isEqualTo("marko");
    }

    @Test
    void authorCommentOnOwnPostPublishesNothing() {
        long postId = savePost();
        CommentDTO created = commentService.create(postId, new CreateCommentDTO("Mine"), AUTHOR);

        queue.assertNone("COMMENT_CREATED", created.id(), Duration.ofSeconds(2));
    }

    @Test
    void rolledBackCreatePublishesNothing() {
        long postId = savePost();

        transactions.executeWithoutResult(status -> {
            commentService.create(postId, new CreateCommentDTO("Never"), COMMENTER);
            status.setRollbackOnly();
        });

        queue.assertNoneOfType("COMMENT_CREATED", Duration.ofSeconds(2));
    }

    @Test
    void adminRemovalPutsCommentRemovedOnTheQueue() {
        long postId = savePost();
        CommentDTO created = commentService.create(postId, new CreateCommentDTO("Spam"), COMMENTER);

        commentService.delete(created.id(), ADMIN);

        JsonNode event = queue.await("COMMENT_REMOVED", created.id());
        JsonNode payload = event.path("payload");
        assertThat(payload.path("postId").asLong()).isEqualTo(postId);
        assertThat(payload.path("commentId").asLong()).isEqualTo(created.id());
        assertThat(payload.path("commentAuthorId").asLong()).isEqualTo(42L);
        assertThat(payload.path("postTitle").asString()).isEqualTo("Title");
        assertThat(payload.path("removedBy").asLong()).isEqualTo(1L);
    }

    @Test
    void repeatedRemovalPublishesOnlyOneEvent() {
        long postId = savePost();
        CommentDTO created = commentService.create(postId, new CreateCommentDTO("Spam"), COMMENTER);

        commentService.delete(created.id(), ADMIN);
        commentService.delete(created.id(), ADMIN);

        queue.await("COMMENT_REMOVED", created.id());
        queue.assertNone("COMMENT_REMOVED", created.id(), Duration.ofSeconds(2));
    }

    @Test
    void authorRemovalPublishesNothing() {
        long postId = savePost();
        CommentDTO created = commentService.create(postId, new CreateCommentDTO("Mine"), AUTHOR);

        commentService.delete(created.id(), AUTHOR);

        queue.assertNone("COMMENT_REMOVED", created.id(), Duration.ofSeconds(2));
    }

    private long savePost() {
        long id = posts.save(new Post("Title", AUTHOR.id(), AUTHOR.username(), 100L, "java")).getId();
        createdPostIds.add(id);
        return id;
    }

    /** Reads notification-service's queue in Moto, matching the events we can only identify by their payload. */
    private static final class NotificationQueue {
        private final SqsClient sqs;
        private final JsonMapper json;
        private final String url;

        private NotificationQueue(SqsClient sqs, JsonMapper json, String queueName) {
            this.sqs = sqs;
            this.json = json;
            this.url = sqs.getQueueUrl(request -> request.queueName(queueName)).queueUrl();
        }

        /** Reads and deletes rather than PurgeQueue, which SQS allows only once a minute per queue. */
        private void clear() {
            while (true) {
                var messages = sqs.receiveMessage(request -> request.queueUrl(url)
                        .maxNumberOfMessages(10).waitTimeSeconds(0)).messages();
                if (messages.isEmpty()) {
                    return;
                }
                messages.forEach(this::delete);
            }
        }

        private JsonNode await(String type, long commentId) {
            Instant deadline = Instant.now().plusSeconds(10);
            while (Instant.now().isBefore(deadline)) {
                JsonNode found = readOnce((node) -> matches(node, type, commentId));
                if (found != null) {
                    return found;
                }
            }
            throw new AssertionError(type + " for comment " + commentId + " never reached the queue");
        }

        private void assertNone(String type, long commentId, Duration wait) {
            Instant deadline = Instant.now().plus(wait);
            while (Instant.now().isBefore(deadline)) {
                JsonNode found = readOnce(node -> matches(node, type, commentId));
                if (found != null) {
                    throw new AssertionError(type + " for comment " + commentId + " reached the queue unexpectedly");
                }
            }
        }

        private void assertNoneOfType(String type, Duration wait) {
            Instant deadline = Instant.now().plus(wait);
            while (Instant.now().isBefore(deadline)) {
                JsonNode found = readOnce(node -> type.equals(node.path("type").asString()));
                if (found != null) {
                    throw new AssertionError(type + " reached the queue unexpectedly");
                }
            }
        }

        private JsonNode readOnce(java.util.function.Predicate<JsonNode> matches) {
            var messages = sqs.receiveMessage(request -> request.queueUrl(url)
                    .maxNumberOfMessages(10).waitTimeSeconds(1)).messages();
            JsonNode found = null;
            for (var message : messages) {
                JsonNode node = json.readTree(message.body());
                delete(message);
                if (found == null && matches.test(node)) {
                    found = node;
                }
            }
            return found;
        }

        private void delete(software.amazon.awssdk.services.sqs.model.Message message) {
            sqs.deleteMessage(request -> request.queueUrl(url).receiptHandle(message.receiptHandle()));
        }

        private static boolean matches(JsonNode node, String type, long commentId) {
            return type.equals(node.path("type").asString())
                    && commentId == node.path("payload").path("commentId").asLong();
        }
    }
}
