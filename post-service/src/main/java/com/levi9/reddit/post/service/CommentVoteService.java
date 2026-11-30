package com.levi9.reddit.post.service;

import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.CommentVote;
import com.levi9.reddit.post.entity.CommentVoteId;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.exception.CommentNotFoundException;
import com.levi9.reddit.post.exception.InvalidVoteException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.exception.SelfVoteException;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.CommentVoteRepository;
import com.levi9.reddit.post.repository.PostRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps vote rows and the cached score together, using the same parent lock as comment deletion. */
@Service
@RequiredArgsConstructor
public class CommentVoteService {
    private final PostRepository posts;
    private final CommentRepository comments;
    private final CommentVoteRepository votes;

    @Transactional
    public void vote(long commentId, short value, Actor actor) {
        if (value != -1 && value != 1) {
            throw new InvalidVoteException(value);
        }
        Comment comment = loadVotable(commentId, actor);
        CommentVoteId id = new CommentVoteId(commentId, actor.id());
        Optional<CommentVote> existing = votes.findById(id);
        short old = existing.map(CommentVote::getValue).orElse((short) 0);
        if (old == value) {
            return;
        }
        if (existing.isPresent()) {
            existing.get().setValue(value);
        } else {
            votes.save(new CommentVote(id, value));
        }
        comment.updateScore(comment.getScore() + value - old);
    }

    @Transactional
    public void unvote(long commentId, Actor actor) {
        Comment comment = loadVotable(commentId, actor);
        Optional<CommentVote> existing = votes.findById(new CommentVoteId(commentId, actor.id()));
        if (existing.isEmpty()) {
            return;
        }
        votes.delete(existing.get());
        comment.updateScore(comment.getScore() - existing.get().getValue());
    }

    private Comment loadVotable(long commentId, Actor actor) {
        // Do not load a managed comment before waiting for the lock: deletion could make it stale.
        long postId = comments.findPostIdById(commentId)
                .orElseThrow(() -> new CommentNotFoundException(commentId));
        Post post = posts.findByIdForUpdate(postId).orElseThrow(() -> new PostNotFoundException(postId));
        if (post.isRemoved()) {
            throw new PostNotFoundException(postId);
        }
        Comment comment = comments.findById(commentId).orElseThrow(() -> new CommentNotFoundException(commentId));
        if (comment.getRemovedAt() != null) {
            throw new CommentNotFoundException(commentId);
        }
        if (comment.getAuthorId() == actor.id()) {
            throw new SelfVoteException("comment", commentId);
        }
        return comment;
    }
}
