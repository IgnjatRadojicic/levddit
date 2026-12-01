package com.levi9.reddit.notification.event;

import com.levi9.reddit.notification.service.NotificationService;
import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives every message on the notification queue and turns it into one call on {@link NotificationService}.
 * Returning normally confirms the message (SQS deletes it); throwing leaves it on the queue, so SQS delivers it again
 * after the visibility timeout and moves it to the dead-letter queue after five receives. Broken JSON, a missing
 * field and a type without a handler all throw, so they end up there instead of becoming a wrong row.
 */
@Component
@RequiredArgsConstructor
class NotificationListener {
    private final JsonMapper json;
    private final NotificationService notifications;

    // The raw JSON text: parsed here, not by the starter, whose conversion relies on a type header producers don't send.
    @SqsListener("${app.notifications.queue-name}")
    void receive(String body) {
        NotificationMessage message = json.readValue(body, NotificationMessage.class);
        // Four fixed types: a plain switch keeps the whole name -> payload -> method mapping in one place. A new type
        // needs a case here and a method on the service; until then it falls into default and goes to the DLQ.
        switch (message.type()) {
            case "COMMENT_CREATED" -> notifications.commentCreated(message, payload(message, CommentCreatedPayload.class));
            case "POST_REMOVED" -> notifications.postRemoved(message, payload(message, PostRemovedPayload.class));
            case "COMMENT_REMOVED" -> notifications.commentRemoved(message, payload(message, CommentRemovedPayload.class));
            case "POST_MILESTONE" -> notifications.postMilestone(message, payload(message, PostMilestonePayload.class));
            // USER_BANNED and USER_REGISTERED included: they wait in the dead-letter queue for the email sender (#231).
            default -> throw new UnhandledNotificationException(message.eventId(), message.type());
        }
    }

    private <T> T payload(NotificationMessage message, Class<T> type) {
        return json.treeToValue(message.payload(), type);
    }
}
