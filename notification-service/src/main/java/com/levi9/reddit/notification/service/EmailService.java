package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.client.Email;
import com.levi9.reddit.notification.client.EmailRejectedException;
import com.levi9.reddit.notification.client.Recipient;
import com.levi9.reddit.notification.client.SesEmailSender;
import com.levi9.reddit.notification.client.UserDirectory;
import com.levi9.reddit.notification.entity.EmailType;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.UserBannedPayload;
import com.levi9.reddit.notification.event.UserRegisteredPayload;
import com.levi9.reddit.notification.repository.EmailRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.function.Function;

/**
 * Sends the ban and welcome emails while the listener still holds the message, so SQS retries a temporary failure
 * (auth-service or SES down, throttling, timeout: the exception goes through) and moves it to the dead-letter queue
 * after five receives. A hopeless one (user deleted, address rejected) is logged and the message confirmed: retrying
 * can never succeed. The emails table stops a repeated delivery from sending again; if the service dies between SES
 * accepting the email and the row being written, one duplicate is possible (accepted). Logs carry user ids, never
 * addresses.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {
    private final EmailRepository emails;
    private final UserDirectory users;
    private final EmailTemplates templates;
    private final SesEmailSender ses;

    public void userBanned(NotificationMessage message, UserBannedPayload payload) {
        send(message, payload.userId(), EmailType.USER_BANNED,
                recipient -> templates.ban(recipient.username(), payload.reason()));
    }

    public void userRegistered(NotificationMessage message, UserRegisteredPayload payload) {
        send(message, payload.userId(), EmailType.USER_REGISTERED,
                recipient -> templates.welcome(recipient.username()));
    }

    // The template is a function of the recipient: the greeting uses the username auth-service has now.
    private void send(NotificationMessage message, long userId, EmailType type, Function<Recipient, Email> template) {
        if (emails.isSent(message.eventId())) {
            log.info("Already emailed {} {}: repeated delivery", type, message.eventId());
            return;
        }
        Optional<Recipient> recipient = users.findForEmail(userId);
        if (recipient.isEmpty()) {
            log.warn("No {} email for {}: user {} is deleted or unknown", type, message.eventId(), userId);
            return;
        }
        try {
            ses.send(recipient.get().email(), template.apply(recipient.get()));
        } catch (EmailRejectedException e) {
            log.warn("No {} email for {}: SES rejected the address of user {} ({})",
                    type, message.eventId(), userId, e.getCause().getMessage());
            return;
        }
        emails.recordSent(message.eventId(), userId, type);
        log.info("Emailed {} {} to user {}", type, message.eventId(), userId);
    }
}
