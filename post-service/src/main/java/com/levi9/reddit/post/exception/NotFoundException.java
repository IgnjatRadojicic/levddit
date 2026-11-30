package com.levi9.reddit.post.exception;

/** 404. */
public sealed class NotFoundException extends DomainException
        permits PostNotFoundException, ImageNotFoundException, CommentNotFoundException {
    public NotFoundException(ErrorType errorType, String detail) {
        super(errorType, detail);
    }
}
