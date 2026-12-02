package com.levi9.reddit.post;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Predicate;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads notification-service's queue in Moto, for tests that check what post-service published. */
final class NotificationQueue {
    private final SqsClient sqs;
    private final JsonMapper json;
    private final String url;

    NotificationQueue(SqsClient sqs, JsonMapper json, String queueName) {
        this.sqs = sqs;
        this.json = json;
        this.url = queueUrl(sqs, queueName);
    }

    private static String queueUrl(SqsClient sqs, String queueName) {
        try {
            return sqs.getQueueUrl(request -> request.queueName(queueName)).queueUrl();
        } catch (SdkException missing) {
            sqs.createQueue(request -> request.queueName(queueName));
            return sqs.getQueueUrl(request -> request.queueName(queueName)).queueUrl();
        }
    }

    static Predicate<JsonNode> about(String type, String payloadField, long value) {
        return node -> type.equals(node.path("type").asString())
                && value == node.path("payload").path(payloadField).asLong();
    }

    /** Reads and deletes rather than PurgeQueue, which SQS allows only once a minute per queue. */
    void clear() {
        while (true) {
            var messages = sqs.receiveMessage(request -> request.queueUrl(url)
                    .maxNumberOfMessages(10).waitTimeSeconds(0)).messages();
            if (messages.isEmpty()) {
                return;
            }
            messages.forEach(this::delete);
        }
    }

    JsonNode await(String type, String payloadField, long value) {
        return await(about(type, payloadField, value), type + " with " + payloadField + "=" + value);
    }

    JsonNode await(Predicate<JsonNode> matches, String description) {
        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)) {
            JsonNode found = readOnce(matches);
            if (found != null) {
                return found;
            }
        }
        throw new AssertionError(description + " never reached the queue");
    }

    void assertNone(String type, String payloadField, long value, Duration wait) {
        assertNone(about(type, payloadField, value), wait,
                type + " with " + payloadField + "=" + value);
    }

    void assertNoneOfType(String type, Duration wait) {
        assertNone(node -> type.equals(node.path("type").asString()), wait, type);
    }

    private void assertNone(Predicate<JsonNode> matches, Duration wait, String description) {
        Instant deadline = Instant.now().plus(wait);
        while (Instant.now().isBefore(deadline)) {
            JsonNode found = readOnce(matches);
            if (found != null) {
                throw new AssertionError(description + " reached the queue unexpectedly");
            }
        }
    }

    private JsonNode readOnce(Predicate<JsonNode> matches) {
        var messages = sqs.receiveMessage(request -> request.queueUrl(url)
                .maxNumberOfMessages(10).waitTimeSeconds(1)).messages();
        JsonNode found = null;
        for (Message message : messages) {
            JsonNode node = json.readTree(message.body());
            delete(message);
            if (found == null && matches.test(node)) {
                found = node;
            }
        }
        return found;
    }

    private void delete(Message message) {
        sqs.deleteMessage(request -> request.queueUrl(url).receiptHandle(message.receiptHandle()));
    }
}
