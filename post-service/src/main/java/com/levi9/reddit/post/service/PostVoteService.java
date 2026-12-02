package com.levi9.reddit.post.service;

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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reddit-style voting on posts: one vote per user and post, -1 or 1. Repeating a vote is harmless;
 * DELETE takes it back. The cached {@code posts.score} always moves by new minus old in the same
 * transaction as the vote row, and the post row is locked so concurrent votes on one post cannot interleave.
 */
@Service
@RequiredArgsConstructor
public class PostVoteService {
    private static final int[] MILESTONES = {1, 10, 50, 100, 500, 1000};

    private final PostRepository posts;
    private final PostVoteRepository votes;
    private final NotificationEventPublisher notifications;

    /** Cast or change a vote. */
    @Transactional
    public void vote(long postId, short value, Actor actor) {
        // Check the value first: a nonsense vote is a client error whichever post it targeted.
        if (value != -1 && value != 1) {
            throw new InvalidVoteException(value);
        }
        Post post = loadVotable(postId, actor);
        PostVoteId id = new PostVoteId(postId, actor.id());
        Optional<PostVote> existing = votes.findById(id);
        short old = existing.map(PostVote::getValue).orElse((short) 0);
        if (old == value) {
            return; // same arrow again: already the stored vote, nothing to change
        }
        // Milestones count likes, not the score (which also reflects downvotes). The post row is locked, so no
        // concurrent vote can change the count between this read and the write below; a new upvote adds exactly one.
        long upvotesBefore = value == 1 ? votes.countUpvotes(postId) : 0;
        if (existing.isPresent()) {
            existing.get().setValue(value);
        } else {
            votes.save(new PostVote(id, value));
        }
        post.updateScore(post.getScore() + value - old);
        if (value == 1) {
            publishMilestones(post, upvotesBefore, upvotesBefore + 1);
        }
    }

    /** Take a vote back. Without an existing vote this succeeds without changes. */
    @Transactional
    public void unvote(long postId, Actor actor) {
        Post post = loadVotable(postId, actor);
        PostVoteId id = new PostVoteId(postId, actor.id());
        Optional<PostVote> existing = votes.findById(id);
        if (existing.isEmpty()) {
            return;
        }
        votes.delete(existing.get());
        post.updateScore(post.getScore() - existing.get().getValue());
    }

    /** The post's author hears about each milestone the likes just crossed; dedupe belongs to notification-service. */
    private void publishMilestones(Post post, long before, long after) {
        for (int milestone : MILESTONES) {
            if (before < milestone && after >= milestone) {
                notifications.publishAfterCommit(
                        NotificationEventType.POST_MILESTONE,
                        new NotificationPayload.PostMilestone(
                                post.getId(), post.getAuthorId(), post.getTitle(), milestone));
            }
        }
    }

    private Post loadVotable(long postId, Actor actor) {
        Post post = posts.findByIdForUpdate(postId).orElseThrow(() -> new PostNotFoundException(postId));
        if (post.isRemoved()) {
            throw new PostNotFoundException(postId);
        }
        if (actor.isAuthorOf(post)) {
            throw new SelfVoteException(postId);
        }
        return post;
    }
}
