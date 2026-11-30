package com.levi9.reddit.post.exception;

/**
 * Stable error codes sent to clients as the {@code errorType} problem-detail extension.
 * Part of the API contract: renaming a value is a breaking change for the frontend.
 */
public enum ErrorType {
    POST_NOT_FOUND,
    COMMENT_NOT_FOUND,
    COMMENT_REMOVAL_FORBIDDEN,
    NOT_POST_AUTHOR,
    SELF_VOTE,
    INVALID_VOTE,
    POST_REMOVAL_FORBIDDEN,
    NOT_COMMUNITY_MEMBER,
    COMMUNITY_UNAVAILABLE,
    COMMUNITY_SERVICE_UNAVAILABLE,
    TOO_MANY_IMAGES,
    UNSUPPORTED_IMAGE_TYPE,
    IMAGE_TOO_LARGE,
    IMAGE_DIMENSIONS_TOO_LARGE,
    IMAGE_NOT_FOUND,
    INVALID_QUERY_PARAMETERS
}
