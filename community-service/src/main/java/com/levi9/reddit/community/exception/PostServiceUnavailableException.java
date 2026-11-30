package com.levi9.reddit.community.exception;

/** post-service could not confirm that the community's posts were removed, so the shutdown is rolled back. */
public final class PostServiceUnavailableException extends ServiceUnavailableException {

    public PostServiceUnavailableException(Throwable cause) {
        super(ErrorType.POST_SERVICE_UNAVAILABLE,
                "post-service could not remove the community's posts; try again", cause);
    }
}
