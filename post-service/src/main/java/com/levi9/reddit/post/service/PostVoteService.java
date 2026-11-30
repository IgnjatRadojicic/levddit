package com.levi9.reddit.post.service;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.entity.PostVote;
import com.levi9.reddit.post.entity.PostVoteId;
import com.levi9.reddit.post.exception.InvalidVoteException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.exception.SelfVoteException;
import com.levi9.reddit.post.repository.PostRepository;
import com.levi9.reddit.post.repository.PostVoteRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reddit-style voting on posts: one vote per user and post, -1 or 1. Clicking the same arrow twice takes the vote
 * back; the other arrow switches it. The cached {@code posts.score} always moves by new minus old in the same
 * transaction as the vote row, and the post row is locked so concurrent votes on one post cannot interleave.
 */
@Service
@RequiredArgsConstructor
public class PostVoteService {
    private final PostRepository posts;
    private final PostVoteRepository votes;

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
        if (existing.isPresent()) {
            existing.get().setValue(value);
        } else {
            votes.save(new PostVote(id, value));
        }
        post.updateScore(post.getScore() + value - old);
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
