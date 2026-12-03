package com.levi9.reddit.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.levi9.reddit.notification.service.EmailService;
import com.levi9.reddit.notification.service.NotificationService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import tools.jackson.databind.json.JsonMapper;

/**
 * Parsing and routing with the JsonMapper Spring Boot configures (the one production uses), against the payload
 * contract with the producers. Anything the listener can't trust throws, so the message is never confirmed.
 */
@SpringJUnitConfig
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
class NotificationListenerTest {
    private static final String EVENT_ID = "6f1c2d3e-0000-4000-8000-000000000001";

    @Autowired
    private JsonMapper json;

    private final NotificationService notifications = mock(NotificationService.class);
    private final EmailService emails = mock(EmailService.class);
    private NotificationListener listener;

    @BeforeEach
    void setUp() {
        listener = new NotificationListener(json, notifications, emails);
    }

    @Test
    void aCommentEventReachesTheServiceWithItsPayload() {
        listener.receive(event("COMMENT_CREATED", """
                {"postId":9,"postAuthorId":1,"postTitle":"Hello","commentId":13,"actorId":2,"actorUsername":"ana"}"""));

        var message = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(notifications).commentCreated(message.capture(),
                eq(new CommentCreatedPayload(9L, 1L, "Hello", 13L, 2L, "ana")));
        assertThat(message.getValue().eventId()).isEqualTo(UUID.fromString(EVENT_ID));
        assertThat(message.getValue().occurredAt()).isEqualTo(Instant.parse("2026-12-01T13:40:00Z"));
    }

    @Test
    void eachInAppTypeReachesItsOwnMethod() {
        listener.receive(event("POST_REMOVED", """
                {"postId":9,"postAuthorId":1,"postTitle":"Hello","removedBy":5}"""));
        listener.receive(event("COMMENT_REMOVED", """
                {"postId":9,"commentId":13,"commentAuthorId":2,"postTitle":"Hello","removedBy":5}"""));
        listener.receive(event("POST_MILESTONE", """
                {"postId":9,"postAuthorId":1,"postTitle":"Hello","milestone":10}"""));

        verify(notifications).postRemoved(any(), eq(new PostRemovedPayload(9L, 1L, "Hello", 5L)));
        verify(notifications).commentRemoved(any(),
                eq(new CommentRemovedPayload(9L, 13L, 2L, "Hello", 5L)));
        verify(notifications).postMilestone(any(), eq(new PostMilestonePayload(9L, 1L, "Hello", 10)));
    }

    /** A producer may add fields; only removing or renaming one breaks the contract. */
    @Test
    void extraFieldsAreIgnored() {
        listener.receive(event("POST_MILESTONE", """
                {"postId":9,"postAuthorId":1,"postTitle":"Hello","milestone":10,"score":11}"""));

        verify(notifications).postMilestone(any(), eq(new PostMilestonePayload(9L, 1L, "Hello", 10)));
    }

    @Test
    void aMissingFieldIsRejectedInsteadOfBecomingNullOrZero() {
        assertThatThrownBy(() -> listener.receive(event("COMMENT_CREATED", """
                {"postId":9,"postTitle":"Hello","commentId":13,"actorId":2,"actorUsername":"ana"}""")))
                .hasStackTraceContaining("postAuthorId");
        verifyNoInteractions(notifications);
    }

    @Test
    void aBanReachesTheEmailServiceWithItsPayload() {
        listener.receive(event("USER_BANNED", """
                {"userId":42,"username":"marko","reason":"Spam"}"""));

        verify(emails).userBanned(any(), eq(new UserBannedPayload(42L, "marko", "Spam")));
        verifyNoInteractions(notifications);
    }

    @Test
    void aRegistrationReachesTheEmailService() {
        listener.receive(event("USER_REGISTERED", """
                {"userId":42,"username":"marko"}"""));

        verify(emails).userRegistered(any(), eq(new UserRegisteredPayload(42L, "marko")));
        verifyNoInteractions(notifications);
    }

    @Test
    void anEmailVerificationCodeReachesTheEmailService() {
        listener.receive(event("EMAIL_VERIFICATION", """
                {"userId":42,"code":"012345"}"""));

        verify(emails).emailVerification(any(), eq(new EmailVerificationPayload(42L, "012345")));
        verifyNoInteractions(notifications);
    }

    @Test
    void aSignUpCodeReachesTheEmailService() {
        listener.receive(event("REGISTRATION_VERIFICATION", """
                {"registrationId":7,"code":"012345"}"""));

        verify(emails).registrationVerification(any(),
                eq(new com.levi9.reddit.notification.event.RegistrationVerificationPayload(7L, "012345")));
        verifyNoInteractions(notifications);
    }

    @Test
    void aBanWithoutAReasonIsRejected() {
        assertThatThrownBy(() -> listener.receive(event("USER_BANNED", """
                {"userId":42,"username":"marko"}""")))
                .hasStackTraceContaining("reason");
        verifyNoInteractions(emails);
    }

    @Test
    void anUnknownTypeIsRejected() {
        assertThatThrownBy(() -> listener.receive(event("SOMETHING_NEW", "{}")))
                .isInstanceOf(UnhandledNotificationException.class)
                .hasMessageContaining("SOMETHING_NEW");
        verifyNoInteractions(notifications, emails);
    }

    @Test
    void brokenJsonOrAMissingEnvelopeFieldIsRejected() {
        assertThatThrownBy(() -> listener.receive("not json")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> listener.receive("""
                {"type":"COMMENT_CREATED","occurredAt":"2026-12-01T13:40:00Z","payload":{}}""")) // no eventId
                .hasStackTraceContaining("eventId");
        verifyNoInteractions(notifications);
    }

    private static String event(String type, String payload) {
        return """
                {"eventId":"%s","type":"%s","occurredAt":"2026-12-01T13:40:00Z","payload":%s}"""
                .formatted(EVENT_ID, type, payload);
    }
}
