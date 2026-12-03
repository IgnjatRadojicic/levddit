package com.levi9.reddit.auth.notification;

/**
 * The code for a pending sign-up. Its address comes from {@code GET /internal/pending-registrations/{id}}, so the
 * message carries no email address, like every other event.
 */
public record RegistrationVerificationPayload(Long registrationId, String code) {
}
