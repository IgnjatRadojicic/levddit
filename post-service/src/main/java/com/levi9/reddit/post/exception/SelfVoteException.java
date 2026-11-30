package com.levi9.reddit.post.exception;

/** 422: the caller tried to vote on their own post. */
public final class SelfVoteException extends ValidationException {
    public SelfVoteException(long postId) {
        super(ErrorType.SELF_VOTE, "You cannot vote on your own post: " + postId);
    }
}
