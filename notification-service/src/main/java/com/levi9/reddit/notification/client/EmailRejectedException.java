package com.levi9.reddit.notification.client;

/**
 * SES refused this email for good: the address is rejected (in the sandbox: not verified) or malformed. Retrying can
 * never succeed, so the caller logs it and confirms the message instead of letting SQS retry.
 * <p>
 * Carries only SES's error code and request id, not SES's message or exception: that message names the rejected
 * identities, i.e. the recipient's address, which must never reach the logs.
 */
public class EmailRejectedException extends RuntimeException {
    private final String errorCode;
    private final String requestId;

    public EmailRejectedException(String errorCode, String requestId) {
        super("SES rejected the email (" + errorCode + ", request " + requestId + ")");
        this.errorCode = errorCode;
        this.requestId = requestId;
    }

    public String errorCode() {
        return errorCode;
    }

    public String requestId() {
        return requestId;
    }
}
