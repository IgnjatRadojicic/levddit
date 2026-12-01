package com.levi9.reddit.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.CommentVote;
import com.levi9.reddit.post.entity.CommentVoteId;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.exception.CommentNotFoundException;
import com.levi9.reddit.post.exception.InvalidVoteException;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.CommentVoteRepository;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.service.CommentCommandService;
import com.levi9.reddit.post.service.CommentVoteService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Comment vote HTTP behavior and score consistency against real PostgreSQL. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommentVoteIntegrationTests {

    private static final long AUTHOR = 42L;

    @Autowired private MockMvc mockMvc;
    @Autowired private PostRepository posts;
    @Autowired private CommentRepository comments;
    @Autowired private CommentVoteRepository votes;
    @Autowired private CommentVoteService voteService;
    @Autowired private CommentCommandService commentService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;

    @Test
    void castSwitchRepeatAndRemove_keepVoteAndScoreInSync() throws Exception {
        long commentId = newComment();

        cast(commentId, 6L, 1).andExpect(status().isNoContent());
        reload();
        assertScoreAndVotes(commentId, 1, 1);

        cast(commentId, 6L, -1).andExpect(status().isNoContent());
        reload();
        assertScoreAndVotes(commentId, -1, -1);

        cast(commentId, 6L, -1).andExpect(status().isNoContent());
        reload();
        assertScoreAndVotes(commentId, -1, -1);

        mockMvc.perform(delete("/api/comments/{id}/vote", commentId).with(as(6L, "ana")))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/comments/{id}/vote", commentId).with(as(6L, "ana")))
                .andExpect(status().isNoContent());
        reload();
        assertScoreAndVotes(commentId, 0, 0);
        assertThat(votes.findById(new CommentVoteId(commentId, 6L))).isEmpty();
    }

    @Test
    void votersAreIndependent() throws Exception {
        long commentId = newComment();

        cast(commentId, 6L, 1).andExpect(status().isNoContent());
        cast(commentId, 7L, -1).andExpect(status().isNoContent());
        reload();

        assertThat(score(commentId)).isZero();
        assertThat(votes.findById(new CommentVoteId(commentId, 6L)).orElseThrow().getValue()).isEqualTo((short) 1);
        assertThat(votes.findById(new CommentVoteId(commentId, 7L)).orElseThrow().getValue()).isEqualTo((short) -1);
    }

    @Test
    void commentPagesShowOnlyTheViewingUsersVotes() throws Exception {
        long commentId = newComment();
        long postId = comments.findById(commentId).orElseThrow().getPostId();
        long secondId = comments.save(new Comment(postId, AUTHOR, "writer", "Second")).getId();
        cast(commentId, 6L, 1).andExpect(status().isNoContent());
        cast(commentId, 7L, -1).andExpect(status().isNoContent());
        cast(secondId, 6L, -1).andExpect(status().isNoContent());
        reload();

        mockMvc.perform(get("/api/posts/{id}/comments", postId).with(as(6L, "ana")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].myVote").value(-1))
                .andExpect(jsonPath("$.content[1].myVote").value(1));
        mockMvc.perform(get("/api/posts/{id}/comments", postId).with(as(7L, "marko")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].myVote").value(nullValue()))
                .andExpect(jsonPath("$.content[1].myVote").value(-1));
        mockMvc.perform(get("/api/posts/{id}/comments", postId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].myVote").value(nullValue()))
                .andExpect(jsonPath("$.content[1].myVote").value(nullValue()));
    }

    @Test
    void authorAndRemovedTargetsCannotBeVotedOn() throws Exception {
        long ownComment = newComment();
        cast(ownComment, AUTHOR, 1).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorType").value("SELF_VOTE"))
                .andExpect(jsonPath("$.detail").value("You cannot vote on your own comment: " + ownComment));

        long removedComment = newComment();
        comments.findById(removedComment).orElseThrow().remove(99L, Instant.now());
        reload();
        cast(removedComment, 6L, 1).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("COMMENT_NOT_FOUND"));
        mockMvc.perform(delete("/api/comments/{id}/vote", removedComment).with(as(6L, "ana")))
                .andExpect(status().isNotFound());

        long parentRemovedComment = newComment();
        long postId = comments.findById(parentRemovedComment).orElseThrow().getPostId();
        posts.findById(postId).orElseThrow().remove(AUTHOR, Instant.now());
        reload();
        cast(parentRemovedComment, 6L, 1).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("POST_NOT_FOUND"));
    }

    @Test
    void missingComment_isNotFoundAndInvalidValueIsRejected() throws Exception {
        long missingId = Long.MAX_VALUE;
        cast(missingId, 6L, 1).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorType").value("COMMENT_NOT_FOUND"));
        assertThatThrownBy(() -> voteService.vote(missingId, (short) 0, new Actor(6L, "ana", false)))
                .isInstanceOf(InvalidVoteException.class);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentVotes_serializeAndKeepScoreEqualToVoteRows() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        long[] ids = transaction.execute(status -> {
            long postId = posts.save(new Post("Title", AUTHOR, "writer", 100L, "java")).getId();
            long commentId = comments.save(new Comment(postId, AUTHOR, "writer", "Comment")).getId();
            posts.findById(postId).orElseThrow().updateCommentCount(1);
            return new long[] {postId, commentId};
        });
        long postId = ids[0];
        long commentId = ids[1];

        try (var executor = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            var upvote = executor.submit(() -> {
                start.await();
                voteService.vote(commentId, (short) 1, new Actor(6L, "ana", false));
                return null;
            });
            var downvote = executor.submit(() -> {
                start.await();
                voteService.vote(commentId, (short) -1, new Actor(7L, "marko", false));
                return null;
            });
            start.countDown();
            upvote.get(10, TimeUnit.SECONDS);
            downvote.get(10, TimeUnit.SECONDS);

            int[] invariant = transaction.execute(status -> {
                int score = comments.findById(commentId).orElseThrow().getScore();
                List<CommentVote> rows = votes.findAll().stream()
                        .filter(vote -> vote.getId().getCommentId() == commentId).toList();
                int sum = rows.stream().mapToInt(CommentVote::getValue).sum();
                return new int[] {score, sum, rows.size()};
            });
            assertThat(invariant[0]).isEqualTo(invariant[1]);
            assertThat(invariant).containsExactly(0, 0, 2);
        } finally {
            transaction.executeWithoutResult(status -> {
                List<CommentVote> commentVotes = votes.findAll().stream()
                        .filter(vote -> vote.getId().getCommentId() == commentId).toList();
                votes.deleteAll(commentVotes);
                comments.deleteById(commentId);
                posts.deleteById(postId);
            });
        }

    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void voteWaitingOnParentLock_observesCommittedCommentRemoval() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        long[] ids = transaction.execute(status -> {
            long postId = posts.save(new Post("Title", AUTHOR, "writer", 100L, "java")).getId();
            long commentId = comments.save(new Comment(postId, AUTHOR, "writer", "Comment")).getId();
            posts.findById(postId).orElseThrow().updateCommentCount(1);
            return new long[] {postId, commentId};
        });
        long postId = ids[0];
        long commentId = ids[1];
        var voteStarted = new CountDownLatch(1);
        var pendingVote = new AtomicReference<Future<Boolean>>();
        boolean[] voteSucceeded = {false};

        try (var executor = Executors.newSingleThreadExecutor()) {
            transaction.executeWithoutResult(status -> {
                posts.findByIdForUpdate(postId).orElseThrow();
                pendingVote.set(executor.submit(() -> {
                    voteStarted.countDown();
                    try {
                        voteService.vote(commentId, (short) 1, new Actor(6L, "ana", false));
                        return true;
                    } catch (CommentNotFoundException removedWhileWaiting) {
                        return false;
                    }
                }));
                try {
                    if (!voteStarted.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("vote did not start");
                    }
                    // Keep the parent row locked while removal runs in this transaction. The vote cannot pass its
                    // own parent lock until this transaction commits the soft removal.
                    commentService.delete(commentId, new Actor(AUTHOR, "writer", false));
                } catch (Exception e) {
                    throw new IllegalStateException("vote/removal race did not complete", e);
                }
            });
            voteSucceeded[0] = pendingVote.get().get(10, TimeUnit.SECONDS);

            int[] invariant = transaction.execute(status -> {
                Comment removed = comments.findById(commentId).orElseThrow();
                int sum = votes.findAll().stream()
                        .filter(vote -> vote.getId().getCommentId() == commentId)
                        .mapToInt(CommentVote::getValue).sum();
                return new int[] {removed.getScore(), sum, removed.getRemovedAt() != null ? 1 : 0};
            });
            assertThat(invariant[2]).isEqualTo(1);
            assertThat(invariant[0]).isEqualTo(invariant[1]);
            assertThat(voteSucceeded[0]).isFalse();
            assertThat(invariant).containsExactly(0, 0, 1);
        } finally {
            transaction.executeWithoutResult(status -> {
                List<CommentVote> commentVotes = votes.findAll().stream()
                        .filter(vote -> vote.getId().getCommentId() == commentId).toList();
                votes.deleteAll(commentVotes);
                comments.deleteById(commentId);
                posts.deleteById(postId);
            });
        }
    }

    private long newComment() {
        long postId = posts.save(new Post("Title", AUTHOR, "writer", 100L, "java")).getId();
        return comments.save(new Comment(postId, AUTHOR, "writer", "Comment")).getId();
    }

    private org.springframework.test.web.servlet.ResultActions cast(long id, long userId, int value) throws Exception {
        return mockMvc.perform(put("/api/comments/{id}/vote", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":" + value + "}")
                .with(as(userId, "voter" + userId)));
    }

    private void reload() {
        entityManager.flush();
        entityManager.clear();
    }

    private void assertScoreAndVotes(long commentId, int expectedScore, int expectedVote) {
        assertThat(score(commentId)).isEqualTo(expectedScore);
        short storedVote = votes.findById(new CommentVoteId(commentId, 6L))
                .map(CommentVote::getValue).orElse((short) 0);
        assertThat(storedVote).isEqualTo((short) expectedVote);
    }

    private int score(long commentId) {
        return comments.findById(commentId).orElseThrow().getScore();
    }

    private static JwtRequestPostProcessor as(long id, String username) {
        return jwt().jwt(j -> j.subject(String.valueOf(id))
                .claim("username", username)
                .claim("roles", List.of("USER")));
    }
}
