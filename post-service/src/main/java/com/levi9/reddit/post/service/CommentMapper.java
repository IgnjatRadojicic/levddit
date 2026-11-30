package com.levi9.reddit.post.service;

import com.levi9.reddit.post.dto.CommentDTO;
import com.levi9.reddit.post.entity.Comment;

final class CommentMapper {
    private CommentMapper() {}

    static CommentDTO toResponse(Comment comment) {
        return new CommentDTO(comment.getId(), comment.getPostId(), comment.getAuthorId(),
                comment.getAuthorUsername(), comment.getContent(), comment.getScore(), comment.getCreatedAt());
    }
}
