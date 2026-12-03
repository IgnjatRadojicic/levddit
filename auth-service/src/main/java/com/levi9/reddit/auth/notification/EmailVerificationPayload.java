package com.levi9.reddit.auth.notification;

/** Short-lived verification code; SQS encrypts messages at rest and the publisher never logs payloads. */
public record EmailVerificationPayload(Long userId, String code) {
}
