package com.levi9.reddit.post.exception;

public final class CommentNotFoundException extends NotFoundException {
    public CommentNotFoundException(Long id) {
        super(ErrorType.COMMENT_NOT_FOUND, "Comment not found: " + id);
    }
}
