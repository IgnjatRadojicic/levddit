package com.levi9.reddit.post.notification;

import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
public class NotificationEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(NotificationEventPublisher.class);

    private final SqsClient sqs;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String queueName;
    private volatile String queueUrl;

    public NotificationEventPublisher(
            SqsClient sqs,
            JsonMapper jsonMapper,
            Clock clock,
            @Value("${app.notifications.queue-name}") String queueName
    ) {
        this.sqs = sqs;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.queueName = queueName;
    }

    public void publishAfterCommit(NotificationEventType type, NotificationPayload payload) {
        try {
            UUID eventId = UUID.randomUUID();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        send(eventId, type, payload);
                    }
                });
            } else {
                send(eventId, type, payload);
            }
        } catch (RuntimeException e) {
            log.warn("Could not schedule notification event of type {}; the main action is unaffected", type, e);
        }
    }

    private void send(UUID eventId, NotificationEventType type, NotificationPayload payload) {
        try {
            NotificationEvent event = NotificationEvent.create(eventId, type, payload, clock);
            String body = jsonMapper.writeValueAsString(event);
            sqs.sendMessage(SendMessageRequest.builder().queueUrl(queueUrl()).messageBody(body).build());
        } catch (RuntimeException e) {
            log.warn("Could not publish notification event {} ({}); the main action is unaffected",
                    eventId, type, e);
        }
    }

    private synchronized String queueUrl() {
        if (queueUrl == null) {
            queueUrl = sqs.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
        }
        return queueUrl;
    }
}
