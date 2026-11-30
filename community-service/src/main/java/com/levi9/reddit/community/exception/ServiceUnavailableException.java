package com.levi9.reddit.community.exception;

/**
 * 503. A service community-service depends on could not answer (down, timed out or failed), so the shutdown could
 * not be completed. Worth retrying; the cause goes to the log, never into the client-visible detail.
 */
public sealed class ServiceUnavailableException extends DomainException
        permits PostServiceUnavailableException {

    public ServiceUnavailableException(ErrorType errorType, String detail, Throwable cause) {
        super(errorType, detail, cause);
    }
}
