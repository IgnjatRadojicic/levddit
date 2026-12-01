package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads notification-service's queue in Moto, for tests that check what auth-service published. Messages are
 * matched by event id; every message read is deleted, so leftovers from other tests can't get in the way.
 */
final class NotificationQueue {
    private final SqsClient sqs;
    private final String queueUrl;

    NotificationQueue(SqsClient sqs, NotificationQueueProperties props) {
        this.sqs = sqs;
        this.queueUrl = sqs.getQueueUrl(request -> request.queueName(props.queueName())).queueUrl();
    }

    /** The message for this event; fails if it doesn't arrive within 10 seconds. */
    Message awaitEvent(UUID eventId) {
        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)) {
            Optional<Message> ours = readOnce(eventId);
            if (ours.isPresent()) {
                return ours.get();
            }
        }
        throw new AssertionError("Event " + eventId + " never reached the queue");
    }

    /** Fails if a message for this event arrives within the given time. */
    void assertNoEvent(UUID eventId, Duration wait) {
        Instant deadline = Instant.now().plus(wait);
        while (Instant.now().isBefore(deadline)) {
            if (readOnce(eventId).isPresent()) {
                throw new AssertionError("Event " + eventId + " reached the queue but should not have");
            }
        }
    }

    private Optional<Message> readOnce(UUID eventId) {
        var messages = sqs.receiveMessage(request -> request.queueUrl(queueUrl)
                .maxNumberOfMessages(10).waitTimeSeconds(1)).messages();
        Optional<Message> ours = Optional.empty();
        for (Message message : messages) {
            sqs.deleteMessage(request -> request.queueUrl(queueUrl).receiptHandle(message.receiptHandle()));
            if (message.body().contains(eventId.toString())) {
                ours = Optional.of(message);
            }
        }
        return ours;
    }
}
