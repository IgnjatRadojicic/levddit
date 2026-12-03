package com.levi9.reddit.notification.event;

/** A sign-up's code. No account exists yet: the address comes from auth-service's pending registration. */
public record RegistrationVerificationPayload(Long registrationId, String code) {
}
