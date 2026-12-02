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

        JsonNode event = queue.await("COMMENT_CREATED", "commentId", created.id());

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

        queue.assertNone("COMMENT_CREATED", "commentId", created.id(), Duration.ofSeconds(2));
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

        JsonNode event = queue.await("COMMENT_REMOVED", "commentId", created.id());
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

        queue.await("COMMENT_REMOVED", "commentId", created.id());
        queue.assertNone("COMMENT_REMOVED", "commentId", created.id(), Duration.ofSeconds(2));
    }

    @Test
    void authorRemovalPublishesNothing() {
        long postId = savePost();
        CommentDTO created = commentService.create(postId, new CreateCommentDTO("Mine"), AUTHOR);

        commentService.delete(created.id(), AUTHOR);

        queue.assertNone("COMMENT_REMOVED", "commentId", created.id(), Duration.ofSeconds(2));
    }

    private long savePost() {
        long id = posts.save(new Post("Title", AUTHOR.id(), AUTHOR.username(), 100L, "java")).getId();
        createdPostIds.add(id);
        return id;
    }
}
