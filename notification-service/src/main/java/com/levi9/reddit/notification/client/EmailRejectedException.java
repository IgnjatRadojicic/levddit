package com.levi9.reddit.notification.client;

/**
 * SES refused this email for good: the address is rejected (in the sandbox: not verified) or malformed. Retrying can
 * never succeed, so the caller logs it and confirms the message instead of letting SQS retry.
 */
public class EmailRejectedException extends RuntimeException {
    public EmailRejectedException(Throwable cause) {
        super("SES rejected the email: " + cause.getMessage(), cause);
    }
}
