package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreateCommentDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.notification.NotificationEventPublisher;
import com.levi9.reddit.post.notification.NotificationEventType;
import com.levi9.reddit.post.notification.NotificationPayload;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** What the comment writer reports to notification-service, and what it deliberately does not. */
class CommentWriterNotificationTest {
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Actor AUTHOR = new Actor(7, "writer", false);
    private static final Actor COMMENTER = new Actor(42, "marko", false);
    private static final Actor ADMIN = new Actor(1, "admin", true);

    private final PostRepository posts = mock(PostRepository.class);
    private final CommentRepository comments = mock(CommentRepository.class);
    private final NotificationEventPublisher publisher = mock(NotificationEventPublisher.class);
    private final CommentWriter writer = new CommentWriter(
            posts, comments, Clock.fixed(NOW, ZoneOffset.UTC), publisher);

    private Post post;

    @BeforeEach
    void setUp() {
        post = new Post("Title", AUTHOR.id(), AUTHOR.username(), 100L, "java");
        ReflectionTestUtils.setField(post, "id", 9L);
        when(posts.findByIdForUpdate(9L)).thenReturn(Optional.of(post));
    }

    @Test
    void createPublishesCommentCreatedWithThePostSnapshotAndNewCommentId() {
        when(comments.save(any(Comment.class))).thenAnswer(call -> {
            Comment saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 13L);
            return saved;
        });

        CommentDTO result = writer.create(9L, new CreateCommentDTO("Hello"), COMMENTER);

        assertThat(result.id()).isEqualTo(13L);
        assertThat(post.getCommentCount()).isEqualTo(1);
        verify(publisher).publishAfterCommit(
                NotificationEventType.COMMENT_CREATED,
                new NotificationPayload.CommentCreated(9L, 7L, "Title", 13L, 42L, "marko"));
    }

    @Test
    void selfCommentPublishesNothing() {
        when(comments.save(any(Comment.class))).thenAnswer(call -> {
            Comment saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 14L);
            return saved;
        });

        CommentDTO result = writer.create(9L, new CreateCommentDTO("Hi"), AUTHOR);

        assertThat(result.id()).isEqualTo(14L); // the comment itself is saved as usual
        assertThat(post.getCommentCount()).isEqualTo(1);
        verifyNoInteractions(publisher);
    }

    @Test
    void createOnRemovedPostPublishesNothing() {
        post.remove(AUTHOR.id(), NOW);

        assertThatThrownBy(() -> writer.create(9L, new CreateCommentDTO("Hello"), COMMENTER))
                .isInstanceOf(PostNotFoundException.class);

        verifyNoInteractions(publisher);
    }

    @Test
    void adminRemovalPublishesCommentRemovedWithTheAuthorAndRemover() {
        Comment comment = commentAuthoredBy(43L, "ana");
        post.updateCommentCount(1);
        when(comments.findPostIdById(13L)).thenReturn(Optional.of(9L));
        when(comments.findById(13L)).thenReturn(Optional.of(comment));

        writer.delete(13L, ADMIN);

        assertThat(comment.getRemovedBy()).isEqualTo(1L);
        assertThat(post.getCommentCount()).isZero();
        verify(publisher).publishAfterCommit(
                NotificationEventType.COMMENT_REMOVED,
                new NotificationPayload.CommentRemoved(9L, 13L, 43L, "Title", 1L));
    }

    @Test
    void selfRemovalAndRepeatedRemovalPublishNothing() {
        Comment comment = commentAuthoredBy(42L, "marko");
        post.updateCommentCount(1);
        when(comments.findPostIdById(13L)).thenReturn(Optional.of(9L));
        when(comments.findById(13L)).thenReturn(Optional.of(comment));

        writer.delete(13L, COMMENTER);
        writer.delete(13L, COMMENTER);

        verifyNoInteractions(publisher);
    }

    private static Comment commentAuthoredBy(long authorId, String username) {
        Comment comment = new Comment(9L, authorId, username, "Hi");
        ReflectionTestUtils.setField(comment, "id", 13L);
        return comment;
    }
}
