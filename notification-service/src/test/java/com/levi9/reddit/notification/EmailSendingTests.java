package com.levi9.reddit.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.levi9.reddit.notification.client.Recipient;
import com.levi9.reddit.notification.client.UserDirectory;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.UserBannedPayload;
import com.levi9.reddit.notification.service.EmailService;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ban and welcome events end to end, with auth-service replaced by a stub: the message goes on the (Moto) queue, the
 * email comes out of (Moto) SES, and the emails table records it once. Moto keeps every sent email, so each test uses
 * its own address.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EmailSendingTests {
    @Autowired SqsAsyncClient sqs;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired GenericContainer<?> moto;
    @Value("${app.notifications.queue-name}") String queueName;

    @Autowired EmailService emailService;

    @MockitoBean UserDirectory users;

    @Test
    void aBanIsEmailedWithTheReasonAndRecorded() throws Exception {
        String address = unique("banned");
        when(users.findForEmail(42L)).thenReturn(Optional.of(new Recipient("marko", address)));
        UUID eventId = UUID.randomUUID();

        send(event(eventId, "USER_BANNED", """
                {"userId":42,"username":"marko","reason":"Spam in three communities"}"""));

        awaitEmptyQueue();
        List<JsonNode> sent = emailsTo(address);
        assertThat(sent).hasSize(1);
        assertThat(sent.getFirst().get("subject").asString()).isEqualTo("Your Levddit account has been suspended");
        assertThat(sent.getFirst().get("body").asString()).contains("Spam in three communities");
        assertThat(sent.getFirst().get("source").asString()).isEqualTo(TestcontainersConfiguration.SENDER);
        assertThat(rowsFor(eventId)).isEqualTo(1);
    }

    @Test
    void aRegistrationGetsAWelcomeEmail() throws Exception {
        String address = unique("welcome");
        when(users.findForEmail(7L)).thenReturn(Optional.of(new Recipient("ana", address)));

        send(event(UUID.randomUUID(), "USER_REGISTERED", """
                {"userId":7,"username":"ana"}"""));

        awaitEmptyQueue();
        assertThat(emailsTo(address)).singleElement()
                .satisfies(email -> assertThat(email.get("subject").asString()).isEqualTo("Welcome to Levddit, ana"));
    }

    @Test
    void aVerificationEventSendsTheCodeToTheCurrentEmailAddress() throws Exception {
        String address = unique("verify");
        when(users.findForEmail(8L)).thenReturn(Optional.of(new Recipient("ana", address)));

        send(event(UUID.randomUUID(), "EMAIL_VERIFICATION", """
                {"userId":8,"code":"012345"}"""));

        awaitEmptyQueue();
        assertThat(emailsTo(address)).singleElement().satisfies(email -> {
            assertThat(email.get("subject").asString()).contains("verification code");
            assertThat(email.get("body").asString()).contains("012345")
                    .contains("email=" + URLEncoder.encode(address, StandardCharsets.UTF_8));
        });
    }

    /** No account exists yet: the address is the pending sign-up's, and the row is stored without a recipient. */
    @Test
    void aSignUpCodeGoesToThePendingRegistrationsAddressAndIsRecordedOnce() throws Exception {
        String address = unique("signup");
        when(users.findRegistration(9L)).thenReturn(Optional.of(new Recipient("ana", address)));
        UUID eventId = UUID.randomUUID();

        send(event(eventId, "REGISTRATION_VERIFICATION", """
                {"registrationId":9,"code":"654321"}"""));

        awaitEmptyQueue();
        assertThat(emailsTo(address)).singleElement()
                .satisfies(email -> assertThat(email.get("body").asString()).contains("654321"));
        assertThat(rowsFor(eventId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT recipient_id FROM emails WHERE event_id = ?", Long.class, eventId))
                .isNull();
    }

    /** SQS may deliver a message twice: one email, one row. */
    @Test
    void theSameEventDeliveredTwiceIsEmailedOnce() throws Exception {
        String address = unique("twice");
        when(users.findForEmail(43L)).thenReturn(Optional.of(new Recipient("marko", address)));
        UUID eventId = UUID.randomUUID();
        String ban = event(eventId, "USER_BANNED", """
                {"userId":43,"username":"marko","reason":"Spam"}""");

        send(ban);
        awaitEmptyQueue();
        send(ban);
        awaitEmptyQueue();

        assertThat(emailsTo(address)).hasSize(1);
        assertThat(rowsFor(eventId)).isEqualTo(1);
    }

    /**
     * Two copies of one message handled at the same moment: the lookup is slowed down so both are in flight together.
     * The second waits on the first's claim and then skips, so only one email reaches SES.
     */
    @Test
    void twoCopiesHandledAtTheSameMomentSendOneEmail() throws Exception {
        String address = unique("concurrent");
        when(users.findForEmail(45L)).thenAnswer(invocation -> {
            Thread.sleep(500);
            return Optional.of(new Recipient("marko", address));
        });
        UUID eventId = UUID.randomUUID();
        var message = new NotificationMessage(eventId, "USER_BANNED", Instant.now(), json.createObjectNode());
        var payload = new UserBannedPayload(45L, "marko", "Spam");
        var start = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<?>> copies = List.of(
                    pool.submit(() -> { start.await(); emailService.userBanned(message, payload); return null; }),
                    pool.submit(() -> { start.await(); emailService.userBanned(message, payload); return null; }));
            start.countDown();
            for (Future<?> copy : copies) {
                copy.get(15, TimeUnit.SECONDS);
            }
        }

        assertThat(emailsTo(address)).hasSize(1);
        assertThat(rowsFor(eventId)).isEqualTo(1);
    }

    /** Hopeless: the message is confirmed (the queue empties), nothing is sent or recorded. */
    @Test
    void aDeletedUserGetsNoEmailAndTheMessageIsNotRetried() throws Exception {
        when(users.findForEmail(44L)).thenReturn(Optional.empty());
        UUID eventId = UUID.randomUUID();

        send(event(eventId, "USER_BANNED", """
                {"userId":44,"username":"gone","reason":"Spam"}"""));

        awaitEmptyQueue();
        assertThat(rowsFor(eventId)).isZero();
    }

    private static String unique(String name) {
        return name + "+" + UUID.randomUUID() + "@example.test";
    }

    private static String event(UUID eventId, String type, String payload) {
        return """
                {"eventId":"%s","type":"%s","occurredAt":"%s","payload":%s}"""
                .formatted(eventId, type, Instant.now(), payload);
    }

    private void send(String body) {
        String url = sqs.getQueueUrl(request -> request.queueName(queueName)).join().queueUrl();
        sqs.sendMessage(request -> request.queueUrl(url).messageBody(body)).join();
    }

    /** Waiting plus in flight reaches zero only once the listener confirmed every message. */
    private void awaitEmptyQueue() throws InterruptedException {
        String url = sqs.getQueueUrl(request -> request.queueName(queueName)).join().queueUrl();
        Instant deadline = Instant.now().plusSeconds(15);
        while (true) {
            Map<QueueAttributeName, String> attributes = sqs.getQueueAttributes(request -> request.queueUrl(url)
                    .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                            QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE)).join().attributes();
            int left = Integer.parseInt(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES))
                    + Integer.parseInt(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
            if (left == 0) {
                return;
            }
            assertThat(Instant.now()).as("the listener never confirmed the messages").isBefore(deadline);
            Thread.sleep(200);
        }
    }

    /** Moto's record of sent emails ({@code /moto-api/data.json}, ses.Message) addressed to this recipient. */
    private List<JsonNode> emailsTo(String address) throws Exception {
        String url = "http://" + moto.getHost() + ":" + moto.getMappedPort(5000) + "/moto-api/data.json";
        String body = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString()).body();
        List<JsonNode> sent = new ArrayList<>();
        for (JsonNode email : json.readTree(body).path("ses").path("Message")) {
            for (JsonNode to : email.path("destinations").path("ToAddresses")) {
                if (to.asString().equals(address)) {
                    sent.add(email);
                }
            }
        }
        return sent;
    }

    private Integer rowsFor(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM emails WHERE event_id = ?", Integer.class, eventId);
    }
}
