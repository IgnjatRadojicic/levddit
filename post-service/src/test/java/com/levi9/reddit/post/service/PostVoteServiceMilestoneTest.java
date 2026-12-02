package com.levi9.reddit.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import com.levi9.reddit.post.notification.NotificationEventType;
import com.levi9.reddit.post.notification.NotificationPayload;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Milestones follow the number of likes on the post, never the cached score, which includes downvotes. */
class PostVoteServiceMilestoneTest {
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
        when(votes.findById(VOTE_ID)).thenReturn(Optional.empty());
    }

    @Test
    void firstLikeReachesMilestoneOne() {
        when(votes.countUpvotes(POST_ID)).thenReturn(0L);

        service.vote(POST_ID, (short) 1, VOTER);

        verify(notifications).publishAfterCommit(
                NotificationEventType.POST_MILESTONE,
                new NotificationPayload.PostMilestone(POST_ID, 5L, "Hello", 1));
    }

    @Test
    void tenthLikeReachesMilestoneTen() {
        when(votes.countUpvotes(POST_ID)).thenReturn(9L);

        service.vote(POST_ID, (short) 1, VOTER);

        verify(notifications).publishAfterCommit(
                NotificationEventType.POST_MILESTONE,
                new NotificationPayload.PostMilestone(POST_ID, 5L, "Hello", 10));
    }

    @Test
    void likeAboveEveryMilestonePublishesNothing() {
        when(votes.countUpvotes(POST_ID)).thenReturn(10L);

        service.vote(POST_ID, (short) 1, VOTER);

        verifyNoInteractions(notifications);
    }

    @Test
    void switchingFromDownvoteCountsOneMoreLikeEvenThoughScoreJumpsByTwo() {
        when(votes.findById(VOTE_ID)).thenReturn(Optional.of(new PostVote(VOTE_ID, (short) -1)));
        post.updateScore(-1);
        when(votes.countUpvotes(POST_ID)).thenReturn(9L);

        service.vote(POST_ID, (short) 1, VOTER);

        assertThat(post.getScore()).isEqualTo(1);
        verify(notifications).publishAfterCommit(
                NotificationEventType.POST_MILESTONE,
                new NotificationPayload.PostMilestone(POST_ID, 5L, "Hello", 10));
    }

    @Test
    void sameVoteAgainDoesNotCountOrPublish() {
        when(votes.findById(VOTE_ID)).thenReturn(Optional.of(new PostVote(VOTE_ID, (short) 1)));
        post.updateScore(1);

        service.vote(POST_ID, (short) 1, VOTER);

        verify(votes, never()).countUpvotes(POST_ID);
        verifyNoInteractions(notifications);
    }

    @Test
    void downvoteAndUnvoteNeverPublish() {
        service.vote(POST_ID, (short) -1, VOTER);
        service.unvote(POST_ID, VOTER);

        verify(votes, never()).countUpvotes(POST_ID);
        verifyNoInteractions(notifications);
    }

    @Test
    void invalidSelfOrMissingPostNeverPublish() {
        assertThatThrownBy(() -> service.vote(POST_ID, (short) 0, VOTER))
                .isInstanceOf(InvalidVoteException.class);
        assertThatThrownBy(() -> service.vote(POST_ID, (short) 1, AUTHOR))
                .isInstanceOf(SelfVoteException.class);
        when(posts.findByIdForUpdate(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.vote(99L, (short) 1, VOTER))
                .isInstanceOf(PostNotFoundException.class);

        verifyNoInteractions(notifications);
    }

    private static Post post() {
        Post post = new Post("Hello", AUTHOR.id(), AUTHOR.username(), 7L, "java");
        ReflectionTestUtils.setField(post, "id", POST_ID);
        return post;
    }
}
