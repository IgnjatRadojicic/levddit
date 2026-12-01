package com.levi9.reddit.auth.notification;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Puts events on notification-service's queue as JSON. Never throws: by the time it runs the ban or registration
 * is committed, so a failure here costs one notification and is logged with the event's type and id.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationPublisher {
    private final SqsClient sqs;
    private final JsonMapper json;
    private final NotificationQueueProperties props;

    // SQS addresses a queue by URL; we know its name. Looked up on the first send, not at startup, so auth-service
    // starts without SQS. Two threads racing here both get the same URL, so no lock is needed.
    private volatile String queueUrl;

    public void publish(NotificationEvent<?> event) {
        try {
            String body = json.writeValueAsString(event);
            sqs.sendMessage(request -> request.queueUrl(queueUrl()).messageBody(body));
            log.info("Published {} {}", event.type(), event.eventId());
        } catch (RuntimeException e) {
            log.error("Could not publish {} {}; the notification is lost", event.type(), event.eventId(), e);
        }
    }

    private String queueUrl() {
        String url = queueUrl;
        if (url == null) {
            url = sqs.getQueueUrl(request -> request.queueName(props.queueName())).queueUrl();
            queueUrl = url;
        }
        return url;
    }
}
