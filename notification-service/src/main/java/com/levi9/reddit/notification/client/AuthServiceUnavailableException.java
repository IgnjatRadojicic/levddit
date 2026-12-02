package com.levi9.reddit.notification.client;

/**
 * auth-service couldn't answer the address lookup (down, slow, or an answer without an address). Temporary: the
 * listener lets it through, so the message is not confirmed and SQS retries it.
 */
public class AuthServiceUnavailableException extends RuntimeException {
    public AuthServiceUnavailableException(Throwable cause) {
        super("auth-service could not answer the address lookup", cause);
    }
}
