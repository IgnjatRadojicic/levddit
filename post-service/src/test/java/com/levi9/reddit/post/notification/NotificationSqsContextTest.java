package com.levi9.reddit.post.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NotificationSqsContextTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
            .withUserConfiguration(NotificationSqsConfig.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(NotificationEventPublisher.class)
            .withPropertyValues(
                    "app.notifications.queue-name=levddit-notifications",
                    "app.notifications.region=eu-central-1"
            );

    @Test
    void publisherUsesSpringBootJackson3Mapper() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(JsonMapper.class);
            assertThat(context).hasSingleBean(SqsClient.class);
            assertThat(context).hasSingleBean(NotificationEventPublisher.class);

            JsonMapper mapper = context.getBean(JsonMapper.class);
            NotificationEvent event = new NotificationEvent(
                    UUID.fromString("00000000-0000-0000-0000-000000000001"),
                    NotificationEventType.POST_REMOVED,
                    Instant.parse("2026-12-01T10:00:00Z"),
                    new NotificationPayload.PostRemoved(9L, 42L, null, 99L)
            );
            JsonNode json = mapper.readTree(mapper.writeValueAsString(event));
            assertThat(json.get("type").asText()).isEqualTo("POST_REMOVED");
            assertThat(json.get("payload").get("postAuthorId").asLong()).isEqualTo(42L);
            assertThat(json.get("payload").get("postTitle").isNull()).isTrue();
        });
    }
}
