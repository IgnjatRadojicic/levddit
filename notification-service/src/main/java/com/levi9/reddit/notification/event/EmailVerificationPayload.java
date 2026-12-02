package com.levi9.reddit.notification.event;

public record EmailVerificationPayload(Long userId, String code) {
}
