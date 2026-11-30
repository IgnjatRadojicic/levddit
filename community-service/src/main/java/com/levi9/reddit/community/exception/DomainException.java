package com.levi9.reddit.community.exception;

import lombok.Getter;

import java.util.Objects;

@Getter
public abstract sealed class DomainException extends RuntimeException
        permits NotFoundException, ConflictException, ServiceUnavailableException {
    private final ErrorType errorType;

    protected DomainException(ErrorType errorType, String detail) {
        this(errorType, detail, null);
    }

    protected DomainException(ErrorType errorType, String detail, Throwable cause) {
        super(detail, cause);
        this.errorType = Objects.requireNonNull(errorType, "errorType");
    }
}
