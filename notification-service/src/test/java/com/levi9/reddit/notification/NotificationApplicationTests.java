package com.levi9.reddit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

@SpringBootTest
@AutoConfigureMockMvc
@Import(NotificationApplicationTests.Containers.class)
class NotificationApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SqsAsyncClient sqs;   // the client the starter builds, the same one the listener uses
    @Value("${app.notifications.queue-name}") String queueName;

    @Test
    void startsWithNotificationSchemaAndHealthyDatabase() throws Exception {
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo("notification");
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    /** The listener is connected: a message put on the queue is received and confirmed, so the queue empties. */
    @Test
    void aMessageOnTheQueueIsReceivedAndConfirmed() throws Exception {
        String queueUrl = sqs.getQueueUrl(request -> request.queueName(queueName)).join().queueUrl();

        String comment = """
                {"eventId":"6f1c2d3e-0000-4000-8000-000000000001","type":"COMMENT_CREATED",
                 "occurredAt":"2026-12-01T13:40:00Z","payload":{"postId":9,"postAuthorId":1,"postTitle":"Hello",
                 "commentId":13,"actorId":2,"actorUsername":"ana"}}""";
        sqs.sendMessage(request -> request.queueUrl(queueUrl).messageBody(comment)).join();

        Instant deadline = Instant.now().plusSeconds(15);
        while (messagesOn(queueUrl) > 0) {
            assertThat(Instant.now()).as("the listener never confirmed the message").isBefore(deadline);
            Thread.sleep(200);
        }
    }

    /** Waiting plus in flight (received, not yet confirmed). */
    private int messagesOn(String queueUrl) {
        Map<QueueAttributeName, String> attributes = sqs.getQueueAttributes(request -> request.queueUrl(queueUrl)
                .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                        QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE)).join().attributes();
        return Integer.parseInt(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES))
                + Integer.parseInt(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        private static final String QUEUE = "levddit-notifications";

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
        }

        /**
         * A fake SQS with the queue already in it: the listener refuses to start on a missing queue
         * (queue-not-found-strategy: fail), as it would on AWS, where Terraform creates the queue.
         */
        @Bean
        GenericContainer<?> moto() {
            var moto = new GenericContainer<>(DockerImageName.parse("motoserver/moto:5.2.5")).withExposedPorts(5000);
            moto.start();
            try (var client = SqsClient.builder()
                    .region(Region.EU_CENTRAL_1)
                    .endpointOverride(URI.create(endpoint(moto)))
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test")))
                    .build()) {
                client.createQueue(request -> request.queueName(QUEUE));
            }
            return moto;
        }

        @Bean
        DynamicPropertyRegistrar sqsProperties(GenericContainer<?> moto) {
            return registry -> {
                registry.add("spring.cloud.aws.sqs.endpoint", () -> endpoint(moto));
                registry.add("spring.cloud.aws.region.static", () -> "eu-central-1");
                registry.add("spring.cloud.aws.credentials.access-key", () -> "test");
                registry.add("spring.cloud.aws.credentials.secret-key", () -> "test");
                registry.add("app.notifications.queue-name", () -> QUEUE);
            };
        }

        private static String endpoint(GenericContainer<?> moto) {
            return "http://" + moto.getHost() + ":" + moto.getMappedPort(5000);
        }
    }
}
