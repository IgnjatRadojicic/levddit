package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import com.levi9.reddit.auth.notification.NotificationEvent;
import com.levi9.reddit.auth.notification.NotificationEventType;
import com.levi9.reddit.auth.notification.NotificationPublisher;
import com.levi9.reddit.auth.notification.UserBannedPayload;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * The publisher against a real (Moto) queue: the message on the queue is the JSON contract notification-service
 * reads, and an unreachable SQS never reaches the caller as an exception.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationPublisherTests {
    private static final Clock FIXED = Clock.fixed(Instant.parse("2026-12-01T13:40:00Z"), ZoneOffset.UTC);

    @Autowired
    private NotificationPublisher publisher;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private JsonMapper json;

    @Autowired
    private NotificationQueueProperties props;

    @Test
    void publishPutsTheAgreedJsonOnTheQueue() {
        var event = NotificationEvent.of(NotificationEventType.USER_BANNED,
                new UserBannedPayload(42L, "marko", "Spam"), FIXED);

        publisher.publish(event);

        JsonNode message = json.readTree(receive(event).body());
        assertThat(message.get("eventId").asString()).isEqualTo(event.eventId().toString());
        assertThat(message.get("type").asString()).isEqualTo("USER_BANNED");
        assertThat(message.get("occurredAt").asString()).isEqualTo("2026-12-01T13:40:00Z");
        assertThat(message.get("payload").get("userId").asLong()).isEqualTo(42L);
        assertThat(message.get("payload").get("username").asString()).isEqualTo("marko");
        assertThat(message.get("payload").get("reason").asString()).isEqualTo("Spam");
        assertThat(message.propertyNames()).containsExactlyInAnyOrder("eventId", "type", "occurredAt", "payload");
    }

    @Test
    void publishSwallowsAnUnreachableQueue() {
        // Nothing listens on port 1, so every call fails fast with a connection error.
        var unreachable = SqsClient.builder()
                .region(Region.EU_CENTRAL_1)
                .endpointOverride(URI.create("http://localhost:1"))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(2)))
                .build();
        var failing = new NotificationPublisher(unreachable, json, props);
        var event = NotificationEvent.of(NotificationEventType.USER_BANNED,
                new UserBannedPayload(42L, "marko", "Spam"), FIXED);

        assertThatCode(() -> failing.publish(event)).doesNotThrowAnyException();
    }

    /** Reads the queue until this event's message arrives; other messages are deleted so they can't get in the way. */
    private Message receive(NotificationEvent<?> event) {
        String queueUrl = sqs.getQueueUrl(request -> request.queueName(props.queueName())).queueUrl();
        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)) {
            var messages = sqs.receiveMessage(request -> request.queueUrl(queueUrl)
                    .maxNumberOfMessages(10).waitTimeSeconds(1)).messages();
            Optional<Message> ours = Optional.empty();
            for (Message message : messages) {
                sqs.deleteMessage(request -> request.queueUrl(queueUrl).receiptHandle(message.receiptHandle()));
                if (message.body().contains(event.eventId().toString())) {
                    ours = Optional.of(message);
                }
            }
            if (ours.isPresent()) {
                return ours.get();
            }
        }
        throw new AssertionError("Event " + event.eventId() + " never reached the queue");
    }
}
