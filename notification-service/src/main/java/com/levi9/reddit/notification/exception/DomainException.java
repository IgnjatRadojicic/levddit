package com.levi9.reddit.notification.exception;

import lombok.Getter;

import java.util.Objects;

/**
 * An expected failure a correctly behaving client can cause. Translated to a 4xx by the API layer.
 * Unchecked on purpose: {@code @Transactional} rolls back on runtime exceptions and commits on checked ones.
 * Sealed so the API layer's status mapping is checked by the compiler.
 */
@Getter
public abstract sealed class DomainException extends RuntimeException permits NotFoundException {
    private final ErrorType errorType;

    protected DomainException(ErrorType errorType, String detail) {
        super(detail);
        this.errorType = Objects.requireNonNull(errorType, "errorType");
    }
}
