package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.client.Email;
import com.levi9.reddit.notification.client.EmailRejectedException;
import com.levi9.reddit.notification.client.Recipient;
import com.levi9.reddit.notification.client.EmailSender;
import com.levi9.reddit.notification.client.UserDirectory;
import com.levi9.reddit.notification.entity.EmailType;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.UserBannedPayload;
import com.levi9.reddit.notification.event.EmailVerificationPayload;
import com.levi9.reddit.notification.event.RegistrationVerificationPayload;
import com.levi9.reddit.notification.event.UserRegisteredPayload;
import com.levi9.reddit.notification.repository.EmailRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Sends email while the listener still holds the message, so SQS retries a temporary failure
 * (auth-service or mail transport down, throttling, timeout: the exception goes through) and moves it to the dead-letter queue
 * after five receives. A hopeless one (user deleted, address rejected) is logged and the message confirmed: retrying
 * can never succeed.
 * <p>
 * One transaction per email: claim the event in the emails table first, then look up, render and send, and commit
 * only once the transport accepted it. A second copy of the same message, even one handled at the same moment, waits on the
 * claim and then skips; a failure or a hopeless case rolls the claim back. If the service dies after SES accepted the
 * email but before the commit, one duplicate is possible (accepted). The transaction holds a connection for the
 * lookup and the send, at most about 15 s with their timeouts.
 * <p>
 * Logs carry user or registration ids, never addresses.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {
    private final EmailRepository emails;
    private final UserDirectory users;
    private final EmailTemplates templates;
    private final EmailSender sender;
    private final TransactionOperations transaction;

    public void userBanned(NotificationMessage message, UserBannedPayload payload) {
        send(message, payload.userId(), EmailType.USER_BANNED,
                recipient -> templates.ban(recipient.username(), payload.reason()));
    }

    public void userRegistered(NotificationMessage message, UserRegisteredPayload payload) {
        send(message, payload.userId(), EmailType.USER_REGISTERED,
                recipient -> templates.welcome(recipient.username()));
    }

    public void emailVerification(NotificationMessage message, EmailVerificationPayload payload) {
        send(message, payload.userId(), EmailType.EMAIL_VERIFICATION,
                recipient -> templates.verification(recipient.email(), payload.code()));
    }

    /** A sign-up's code. There is no account yet, so the address is the pending registration's and no user is stored. */
    public void registrationVerification(NotificationMessage message, RegistrationVerificationPayload payload) {
        long registrationId = payload.registrationId();
        send(message, null, "registration " + registrationId, EmailType.REGISTRATION_VERIFICATION,
                () -> users.findRegistration(registrationId),
                recipient -> templates.verification(recipient.email(), payload.code()));
    }

    private void send(NotificationMessage message, long userId, EmailType type, Function<Recipient, Email> template) {
        send(message, userId, "user " + userId, type, () -> users.findForEmail(userId), template);
    }

    // The template is a function of the recipient: the greeting uses the username auth-service has now.
    private void send(NotificationMessage message, Long recipientId, String who, EmailType type,
                      Supplier<Optional<Recipient>> lookup, Function<Recipient, Email> template) {
        transaction.executeWithoutResult(status -> {
            if (!emails.claim(message.eventId(), recipientId, type)) {
                log.info("Already emailed {} {}: repeated delivery", type, message.eventId());
                return;
            }
            Optional<Recipient> recipient = lookup.get();
            if (recipient.isEmpty()) {
                status.setRollbackOnly(); // nothing was sent: no record
                log.warn("No {} email for {}: {} is deleted, expired or unknown", type, message.eventId(), who);
                return;
            }
            try {
                sender.send(recipient.get().email(), template.apply(recipient.get()));
            } catch (EmailRejectedException e) {
                status.setRollbackOnly();
                log.warn("No {} email for {}: SES rejected the address of {} ({}, request {})",
                        type, message.eventId(), who, e.errorCode(), e.requestId());
                return;
            }
            log.info("Emailed {} {} to {}", type, message.eventId(), who);
        });
    }
}
