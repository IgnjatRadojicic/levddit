package com.levi9.reddit.notification.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.levi9.reddit.notification.client.AuthServiceUnavailableException;
import com.levi9.reddit.notification.client.EmailRejectedException;
import com.levi9.reddit.notification.client.Recipient;
import com.levi9.reddit.notification.client.SesEmailSender;
import com.levi9.reddit.notification.client.UserDirectory;
import com.levi9.reddit.notification.entity.EmailType;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.UserBannedPayload;
import com.levi9.reddit.notification.event.UserRegisteredPayload;
import com.levi9.reddit.notification.repository.EmailRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sesv2.model.TooManyRequestsException;
import tools.jackson.databind.node.JsonNodeFactory;

/**
 * The decisions around one email: send once, give up quietly on the hopeless cases (deleted user, rejected address),
 * and let temporary failures through so SQS retries. Delivery through Moto is in {@code EmailSendingTests}.
 */
class EmailServiceTest {
    private static final UUID EVENT = UUID.randomUUID();
    private static final NotificationMessage BAN = message("USER_BANNED");
    private static final UserBannedPayload BANNED = new UserBannedPayload(42L, "marko", "Spam");
    private static final Recipient MARKO = new Recipient("marko", "marko@example.test");

    private final EmailRepository emails = mock(EmailRepository.class);
    private final UserDirectory users = mock(UserDirectory.class);
    private final SesEmailSender ses = mock(SesEmailSender.class);
    private final EmailService service =
            new EmailService(emails, users, new EmailTemplates("https://levddit.example"), ses);

    @Test
    void aBanIsEmailedAndRecorded() {
        when(users.findForEmail(42L)).thenReturn(Optional.of(MARKO));

        service.userBanned(BAN, BANNED);

        verify(ses).send(eq("marko@example.test"), any());
        verify(emails).recordSent(EVENT, 42L, EmailType.USER_BANNED);
    }

    @Test
    void aRegistrationIsEmailedAndRecorded() {
        when(users.findForEmail(42L)).thenReturn(Optional.of(MARKO));

        service.userRegistered(message("USER_REGISTERED"), new UserRegisteredPayload(42L, "marko"));

        verify(ses).send(eq("marko@example.test"), any());
        verify(emails).recordSent(EVENT, 42L, EmailType.USER_REGISTERED);
    }

    @Test
    void anEventAlreadyEmailedIsNotSentAgain() {
        when(emails.isSent(EVENT)).thenReturn(true);

        service.userBanned(BAN, BANNED);

        verifyNoInteractions(users, ses);
        verify(emails, never()).recordSent(any(), anyLong(), any());
    }

    @Test
    void aDeletedUserIsSkippedWithoutARetry() {
        when(users.findForEmail(42L)).thenReturn(Optional.empty());

        assertThatCode(() -> service.userBanned(BAN, BANNED)).doesNotThrowAnyException();

        verifyNoInteractions(ses);
        verify(emails, never()).recordSent(any(), anyLong(), any());
    }

    @Test
    void aRejectedAddressIsSkippedWithoutARetry() {
        when(users.findForEmail(42L)).thenReturn(Optional.of(MARKO));
        doThrow(new EmailRejectedException(new RuntimeException("not verified"))).when(ses).send(anyString(), any());

        assertThatCode(() -> service.userBanned(BAN, BANNED)).doesNotThrowAnyException();

        verify(emails, never()).recordSent(any(), anyLong(), any());
    }

    @Test
    void authServiceDownIsRetried() {
        when(users.findForEmail(42L)).thenThrow(new AuthServiceUnavailableException(new RuntimeException("down")));

        assertThatThrownBy(() -> service.userBanned(BAN, BANNED)).isInstanceOf(AuthServiceUnavailableException.class);

        verifyNoInteractions(ses);
    }

    @Test
    void sesThrottlingIsRetriedAndNothingIsRecorded() {
        when(users.findForEmail(42L)).thenReturn(Optional.of(MARKO));
        doThrow(TooManyRequestsException.builder().message("slow down").build()).when(ses).send(anyString(), any());

        assertThatThrownBy(() -> service.userBanned(BAN, BANNED)).isInstanceOf(TooManyRequestsException.class);

        verify(emails, never()).recordSent(any(), anyLong(), any());
    }

    private static NotificationMessage message(String type) {
        return new NotificationMessage(EVENT, type, Instant.parse("2026-12-01T13:40:00Z"),
                JsonNodeFactory.instance.objectNode());
    }
}
