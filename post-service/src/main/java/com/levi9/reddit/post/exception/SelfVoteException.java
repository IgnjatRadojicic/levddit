package com.levi9.reddit.post.exception;

/** 422: the caller tried to vote on their own content. */
public final class SelfVoteException extends ValidationException {
    public SelfVoteException(long postId) {
        this("post", postId);
    }

    public SelfVoteException(String target, long id) {
        super(ErrorType.SELF_VOTE, "You cannot vote on your own " + target + ": " + id);
    }
}
