package com.levi9.reddit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

/**
 * The whole path: a message put on the (Moto) queue is received, handled and confirmed, and becomes a row.
 * The rules themselves are tested on the service ({@code NotificationServiceTests}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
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

    @Test
    void aCommentOnTheQueueBecomesANotification() throws Exception {
        UUID eventId = UUID.randomUUID();

        send(comment(eventId));

        awaitEmptyQueue();
        assertThat(rowsFor(eventId)).isEqualTo(1);
    }

    /** SQS may deliver a message twice: both copies are confirmed, and only one row exists. */
    @Test
    void theSameMessageDeliveredTwiceGivesOneNotification() throws Exception {
        UUID eventId = UUID.randomUUID();

        send(comment(eventId));
        send(comment(eventId));

        awaitEmptyQueue();
        assertThat(rowsFor(eventId)).isEqualTo(1);
    }

    private static String comment(UUID eventId) {
        return """
                {"eventId":"%s","type":"COMMENT_CREATED","occurredAt":"2026-12-01T13:40:00Z",
                 "payload":{"postId":9,"postAuthorId":1,"postTitle":"Hello","commentId":13,"actorId":2,
                 "actorUsername":"ana"}}""".formatted(eventId);
    }

    private void send(String body) {
        sqs.sendMessage(request -> request.queueUrl(queueUrl()).messageBody(body)).join();
    }

    /** Waiting plus in flight (received, not yet confirmed) reaches zero only once the listener confirmed them all. */
    private void awaitEmptyQueue() throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(15);
        while (messagesOnQueue() > 0) {
            assertThat(Instant.now()).as("the listener never confirmed the messages").isBefore(deadline);
            Thread.sleep(200);
        }
    }

    private int messagesOnQueue() {
        Map<QueueAttributeName, String> attributes = sqs.getQueueAttributes(request -> request.queueUrl(queueUrl())
                .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                        QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE)).join().attributes();
        return Integer.parseInt(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES))
                + Integer.parseInt(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
    }

    private String queueUrl() {
        return sqs.getQueueUrl(request -> request.queueName(queueName)).join().queueUrl();
    }

    private Integer rowsFor(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE event_id = ?", Integer.class, eventId);
    }
}
