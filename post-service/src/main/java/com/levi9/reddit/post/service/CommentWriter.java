package com.levi9.reddit.post.service;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.dto.CreateCommentDTO;
import com.levi9.reddit.post.entity.Actor;
import com.levi9.reddit.post.entity.Comment;
import com.levi9.reddit.post.entity.Post;
import com.levi9.reddit.post.exception.CommentNotFoundException;
import com.levi9.reddit.post.exception.PostNotFoundException;
import com.levi9.reddit.post.repository.CommentRepository;
import com.levi9.reddit.post.repository.PostRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Serializes comment changes and post removal on the post row. */
@Component
@RequiredArgsConstructor
class CommentWriter {
    private final PostRepository posts;
    private final CommentRepository comments;
    private final Clock clock;

    @Transactional
    public CommentDTO create(long postId, CreateCommentDTO request, Actor actor) {
        Post post = lockPost(postId);
        if (post.isRemoved()) {
            throw new PostNotFoundException(postId);
        }
        Comment comment = comments.save(new Comment(postId, actor.id(), actor.username(), request.content()));
        post.updateCommentCount(post.getCommentCount() + 1);
        return CommentMapper.toResponse(comment);
    }

    @Transactional
    public void delete(long commentId, Actor actor) {
        // Fetch only the parent id before locking, so a concurrent delete cannot leave a stale managed entity.
        long postId = comments.findPostIdById(commentId).orElseThrow(() -> new CommentNotFoundException(commentId));
        Post post = lockPost(postId);
        Comment comment = comments.findById(commentId).orElseThrow(() -> new CommentNotFoundException(commentId));
        if (comment.removeBy(actor, clock.instant())) {
            post.updateCommentCount(post.getCommentCount() - 1);
        }
    }

    private Post lockPost(long postId) {
        return posts.findByIdForUpdate(postId).orElseThrow(() -> new PostNotFoundException(postId));
    }
}
