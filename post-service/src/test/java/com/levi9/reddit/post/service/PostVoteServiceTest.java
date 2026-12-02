package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostVote;
import com.levi9.reddit.post.entity.PostVoteId;
import com.levi9.reddit.post.exception.InvalidVoteException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.exception.SelfVoteException;
import com.levi9.reddit.post.notification.NotificationEventPublisher;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class PostVoteServiceTest {

    private static final long POST_ID = 3L;
    private static final Actor AUTHOR = new Actor(5, "marko", false);
    private static final Actor VOTER = new Actor(6, "ana", false);
    private static final PostVoteId VOTE_ID = new PostVoteId(POST_ID, VOTER.id());

    private final PostRepository posts = mock(PostRepository.class);
    private final PostVoteRepository votes = mock(PostVoteRepository.class);
    private final NotificationEventPublisher notifications = mock(NotificationEventPublisher.class);
    private final PostVoteService service = new PostVoteService(posts, votes, notifications);

    private final Post post = post();

    @BeforeEach
    void postExists() {
        when(posts.findByIdForUpdate(POST_ID)).thenReturn(Optional.of(post));
    }

    @Test
    void newUpvote_savesTheVoteAndRaisesTheScore() {
        service.vote(POST_ID, (short) 1, VOTER);

        ArgumentCaptor<PostVote> saved = ArgumentCaptor.forClass(PostVote.class);
        verify(votes).save(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(VOTE_ID);
        assertThat(saved.getValue().getValue()).isEqualTo((short) 1);
        assertThat(post.getScore()).isEqualTo(1);
    }

    @Test
    void newDownvote_lowersTheScore() {
        service.vote(POST_ID, (short) -1, VOTER);

        assertThat(post.getScore()).isEqualTo(-1);
    }

    @Test
    void sameVoteAgain_changesNothing() {
        existingVote((short) 1);
        post.updateScore(1);

        service.vote(POST_ID, (short) 1, VOTER);

        verify(votes, never()).save(any());
        verify(votes, never()).delete(any());
        assertThat(post.getScore()).isEqualTo(1);
    }

    @Test
    void oppositeVote_switchesTheRowAndMovesTheScoreByTwo() {
        PostVote vote = existingVote((short) -1);
        post.updateScore(-1);

        service.vote(POST_ID, (short) 1, VOTER);

        assertThat(vote.getValue()).isEqualTo((short) 1);
        verify(votes, never()).save(any());
        assertThat(post.getScore()).isEqualTo(1);
    }

    @Test
    void unvote_deletesTheVoteAndRestoresTheScore() {
        existingVote((short) -1);
        post.updateScore(-1);

        service.unvote(POST_ID, VOTER);

        verify(votes).delete(any(PostVote.class));
        assertThat(post.getScore()).isZero();
    }

    @Test
    void unvote_withoutAnExistingVote_isANoOp() {
        when(votes.findById(VOTE_ID)).thenReturn(Optional.empty());

        service.unvote(POST_ID, VOTER);

        verify(votes, never()).delete(any());
        assertThat(post.getScore()).isZero();
    }

    @Test
    void author_cannotVote() {
        assertThatThrownBy(() -> service.vote(POST_ID, (short) 1, AUTHOR))
                .isInstanceOf(SelfVoteException.class);
        assertThatThrownBy(() -> service.unvote(POST_ID, AUTHOR))
                .isInstanceOf(SelfVoteException.class);
        verifyNoInteractions(votes);
        assertThat(post.getScore()).isZero();
    }

    @Test
    void invalidValue_isRejectedBeforeAnyDatabaseAccess() {
        assertThatThrownBy(() -> service.vote(POST_ID, (short) 0, VOTER))
                .isInstanceOf(InvalidVoteException.class);
        verifyNoInteractions(votes);
        verify(posts, never()).findByIdForUpdate(any());
    }

    @Test
    void missingPost_isNotFound() {
        when(posts.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.vote(99L, (short) 1, VOTER))
                .isInstanceOf(PostNotFoundException.class);
    }

    @Test
    void removedPost_isNotFound() {
        post.remove(AUTHOR.id(), Instant.parse("2026-11-30T10:00:00Z"));

        assertThatThrownBy(() -> service.vote(POST_ID, (short) 1, VOTER))
                .isInstanceOf(PostNotFoundException.class);
        assertThatThrownBy(() -> service.unvote(POST_ID, VOTER))
                .isInstanceOf(PostNotFoundException.class);
        verifyNoInteractions(votes);
    }

    private PostVote existingVote(short value) {
        PostVote vote = new PostVote(VOTE_ID, value);
        when(votes.findById(VOTE_ID)).thenReturn(Optional.of(vote));
        return vote;
    }

    private static Post post() {
        Post post = new Post("Hello", AUTHOR.id(), AUTHOR.username(), 7L, "java");
        ReflectionTestUtils.setField(post, "id", POST_ID);
        return post;
    }
}
