package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Reads notification-service's queue in Moto, for tests that check what auth-service published. Messages are
 * matched by event id, or by type and username when the event was created inside a service. Every message read is
 * deleted, so leftovers from other tests can't get in the way.
 */
final class NotificationQueue {
    private final SqsClient sqs;
    private final JsonMapper json;
    private final String queueUrl;

    NotificationQueue(SqsClient sqs, NotificationQueueProperties props, JsonMapper json) {
        this.sqs = sqs;
        this.json = json;
        this.queueUrl = sqs.getQueueUrl(request -> request.queueName(props.queueName())).queueUrl();
    }

    /**
     * Empties the queue. For tests that match by type and username: another test may have left a message about the
     * same username, which would otherwise be mistaken for this test's. Reads and deletes rather than PurgeQueue,
     * which SQS (and Moto) allow only once a minute per queue.
     */
    void clear() {
        while (true) {
            var messages = sqs.receiveMessage(request -> request.queueUrl(queueUrl)
                    .maxNumberOfMessages(10).waitTimeSeconds(0)).messages();
            if (messages.isEmpty()) {
                return;
            }
            for (Message message : messages) {
                sqs.deleteMessage(request -> request.queueUrl(queueUrl).receiptHandle(message.receiptHandle()));
            }
        }
    }

    /** The message for this event; fails if it doesn't arrive within 10 seconds. */
    Message awaitEvent(UUID eventId) {
        return await(byEventId(eventId), "Event " + eventId);
    }

    /** The parsed message of this type about this user; fails if it doesn't arrive within 10 seconds. */
    JsonNode awaitEvent(String type, String username) {
        return json.readTree(await(about(type, username), type + " for " + username).body());
    }

    JsonNode awaitEvent(String type, long userId) {
        return json.readTree(await(about(type, userId), type + " for user " + userId).body());
    }

    /** The code sent to this pending sign-up; fails if it doesn't arrive within 10 seconds. */
    JsonNode awaitRegistrationCode(long registrationId) {
        Predicate<String> matches = body -> {
            JsonNode message = json.readTree(body);
            return "REGISTRATION_VERIFICATION".equals(message.path("type").asString())
                    && registrationId == message.path("payload").path("registrationId").asLong();
        };
        return json.readTree(await(matches, "Code for registration " + registrationId).body());
    }

    /** Fails if a message for this event arrives within the given time. */
    void assertNoEvent(UUID eventId, Duration wait) {
        assertNone(byEventId(eventId), wait, "Event " + eventId);
    }

    /** Fails if a message of this type about this user arrives within the given time. */
    void assertNoEvent(String type, String username, Duration wait) {
        assertNone(about(type, username), wait, type + " for " + username);
    }

    void assertNoEvent(String type, long userId, Duration wait) {
        assertNone(about(type, userId), wait, type + " for user " + userId);
    }

    private Message await(Predicate<String> matches, String what) {
        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)) {
            Optional<Message> ours = readOnce(matches);
            if (ours.isPresent()) {
                return ours.get();
            }
        }
        throw new AssertionError(what + " never reached the queue");
    }

    private void assertNone(Predicate<String> matches, Duration wait, String what) {
        Instant deadline = Instant.now().plus(wait);
        while (Instant.now().isBefore(deadline)) {
            if (readOnce(matches).isPresent()) {
                throw new AssertionError(what + " reached the queue but should not have");
            }
        }
    }

    private Optional<Message> readOnce(Predicate<String> matches) {
        var messages = sqs.receiveMessage(request -> request.queueUrl(queueUrl)
                .maxNumberOfMessages(10).waitTimeSeconds(1)).messages();
        Optional<Message> ours = Optional.empty();
        for (Message message : messages) {
            sqs.deleteMessage(request -> request.queueUrl(queueUrl).receiptHandle(message.receiptHandle()));
            if (matches.test(message.body())) {
                ours = Optional.of(message);
            }
        }
        return ours;
    }

    private static Predicate<String> byEventId(UUID eventId) {
        return body -> body.contains(eventId.toString());
    }

    private Predicate<String> about(String type, String username) {
        return body -> {
            JsonNode message = json.readTree(body);
            return type.equals(message.path("type").asString())
                    && username.equals(message.path("payload").path("username").asString());
        };
    }

    private Predicate<String> about(String type, long userId) {
        return body -> {
            JsonNode message = json.readTree(body);
            return type.equals(message.path("type").asString())
                    && userId == message.path("payload").path("userId").asLong();
        };
    }
}
