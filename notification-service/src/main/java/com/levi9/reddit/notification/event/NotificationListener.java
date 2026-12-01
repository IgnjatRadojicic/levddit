package com.levi9.reddit.notification.event;

import io.awspring.cloud.sqs.annotation.SqsListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Receives every message on the notification queue. Returning normally confirms the message (SQS deletes it);
 * throwing leaves it on the queue, so SQS delivers it again after the visibility timeout and moves it to the
 * dead-letter queue after five receives.
 */
@Slf4j
@Component
class NotificationListener {

    // The raw JSON text: parsed here, not by the starter, whose conversion relies on a type header producers don't send.
    @SqsListener("${app.notifications.queue-name}")
    void receive(String body) {
        log.info("Received notification event {}", body); // replaced by parsing and handling (#230, step 3)
    }
}
