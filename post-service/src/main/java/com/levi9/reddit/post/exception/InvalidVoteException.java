package com.levi9.reddit.post.exception;

/** 422: a vote must be an upvote (1) or a downvote (-1). */
public final class InvalidVoteException extends ValidationException {
    public InvalidVoteException(short value) {
        super(ErrorType.INVALID_VOTE, "Vote must be -1 or 1, got " + value);
    }
}
