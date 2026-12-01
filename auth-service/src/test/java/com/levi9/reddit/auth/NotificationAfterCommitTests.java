package com.levi9.reddit.auth;

import com.levi9.reddit.auth.config.NotificationQueueProperties;
import com.levi9.reddit.auth.notification.NotificationEvent;
import com.levi9.reddit.auth.notification.NotificationEventType;
import com.levi9.reddit.auth.notification.UserRegisteredPayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;

/**
 * An event raised with Spring's ApplicationEventPublisher reaches the queue only once its transaction commits:
 * a rolled-back transaction announces nothing, and an event raised outside any transaction is sent at once.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationAfterCommitTests {

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private SqsClient sqs;

    @Autowired
    private NotificationQueueProperties props;

    @Autowired
    private JsonMapper json;

    private NotificationQueue queue;

    @BeforeEach
    void setUp() {
        queue = new NotificationQueue(sqs, props, json);
    }

    @Test
    void anEventRaisedInACommittedTransactionIsSent() {
        var event = registered();

        transaction.executeWithoutResult(status -> events.publishEvent(event));

        queue.awaitEvent(event.eventId());
    }

    @Test
    void anEventRaisedInARolledBackTransactionIsNeverSent() {
        var event = registered();

        transaction.executeWithoutResult(status -> {
            events.publishEvent(event);
            status.setRollbackOnly();
        });

        queue.assertNoEvent(event.eventId(), Duration.ofSeconds(2));
    }

    @Test
    void anEventRaisedOutsideATransactionIsSentAtOnce() {
        var event = registered();

        events.publishEvent(event);

        queue.awaitEvent(event.eventId());
    }

    private static NotificationEvent<UserRegisteredPayload> registered() {
        return NotificationEvent.of(NotificationEventType.USER_REGISTERED,
                new UserRegisteredPayload(7L, "ana"), Clock.systemUTC());
    }
}
