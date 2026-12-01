package com.levi9.reddit.post.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlRequest;
import software.amazon.awssdk.services.sqs.model.GetQueueUrlResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SqsException;

class NotificationEventPublisherTest {
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private final SqsClient sqs = mock(SqsClient.class);
    private final NotificationEventPublisher publisher = new NotificationEventPublisher(
            sqs,
            JsonMapper.builder().addModule(new JavaTimeModule())
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build(),
            Clock.fixed(NOW, ZoneOffset.UTC),
            "notification-events"
    );

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void eventIsSentOnlyAfterCommitWithTheAgreedEnvelope() throws Exception {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenReturn(GetQueueUrlResponse.builder().queueUrl("http://moto:5000/queue").build());
        TransactionSynchronizationManager.initSynchronization();

        var eventId = publisher.publishAfterCommit(
                NotificationEventType.COMMENT_CREATED,
                Map.of("postId", 9L, "commentId", 13L, "actorUsername", "ana")
        );

        verifyNoInteractions(sqs);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);

        ArgumentCaptor<SendMessageRequest> request = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(request.capture());
        assertThat(request.getValue().queueUrl()).isEqualTo("http://moto:5000/queue");
        var json = JsonMapper.builder().addModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build()
                .readTree(request.getValue().messageBody());
        assertThat(json.get("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(json.get("type").asText()).isEqualTo("COMMENT_CREATED");
        assertThat(json.get("occurredAt").asText()).isEqualTo(NOW.toString());
        assertThat(json.get("payload").get("postId").asLong()).isEqualTo(9L);
        assertThat(json.get("payload").get("commentId").asLong()).isEqualTo(13L);
        assertThat(json.get("payload").get("actorUsername").asText()).isEqualTo("ana");
    }

    @Test
    void eventIsNotSentIfTransactionDoesNotCommit() {
        TransactionSynchronizationManager.initSynchronization();

        publisher.publishAfterCommit(NotificationEventType.POST_MILESTONE, Map.of("postId", 9L, "milestone", 10));

        verifyNoInteractions(sqs);
    }

    @Test
    void queueFailureDoesNotEscapeAndBreakTheMainAction() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenThrow(SqsException.builder().message("Moto unavailable").build());

        assertThatCode(() -> publisher.publishAfterCommit(
                NotificationEventType.POST_REMOVED,
                Map.of("postId", 9L)
        )).doesNotThrowAnyException();
    }
}
