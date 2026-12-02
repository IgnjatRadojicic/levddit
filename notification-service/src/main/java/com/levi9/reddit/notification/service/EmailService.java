package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.UnhandledNotificationException;
import com.levi9.reddit.notification.event.UserBannedPayload;
import com.levi9.reddit.notification.event.UserRegisteredPayload;
import org.springframework.stereotype.Service;

/**
 * Sends the ban and welcome emails. Placeholder: the lookup, template and SES send come in #231 step 7. Until then it
 * throws, so the message is not confirmed and waits in the dead-letter queue instead of being lost.
 */
@Service
public class EmailService {

    public void userBanned(NotificationMessage message, UserBannedPayload payload) {
        throw new UnhandledNotificationException(message.eventId(), message.type());
    }

    public void userRegistered(NotificationMessage message, UserRegisteredPayload payload) {
        throw new UnhandledNotificationException(message.eventId(), message.type());
    }
}
