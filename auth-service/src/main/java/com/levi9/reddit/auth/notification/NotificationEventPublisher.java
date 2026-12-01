package com.levi9.reddit.auth.notification;

import java.time.Clock;
import java.util.Map;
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

    public UUID publishAfterCommit(NotificationEventType type, Map<String, Object> payload) {
        NotificationEvent event = NotificationEvent.create(type, payload, clock);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(event);
                }
            });
        } else {
            send(event);
        }
        return event.eventId();
    }

    private void send(NotificationEvent event) {
        try {
            String body = jsonMapper.writeValueAsString(event);
            String queueUrl = sqs.getQueueUrl(GetQueueUrlRequest.builder().queueName(queueName).build()).queueUrl();
            sqs.sendMessage(SendMessageRequest.builder().queueUrl(queueUrl).messageBody(body).build());
        } catch (RuntimeException e) {
            log.warn("Could not publish notification event {} ({}); the main action is unaffected",
                    event.eventId(), event.type(), e);
        }
    }
}
