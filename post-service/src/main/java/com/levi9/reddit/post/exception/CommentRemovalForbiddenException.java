package com.levi9.reddit.post.exception;

public final class CommentRemovalForbiddenException extends ForbiddenException {
    public CommentRemovalForbiddenException(Long id) {
        super(ErrorType.COMMENT_REMOVAL_FORBIDDEN, "Only the author or an admin can remove comment " + id);
    }
}
