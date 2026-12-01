package com.levi9.reddit.post.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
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
import tools.jackson.databind.json.JsonMapper;

class NotificationEventPublisherTest {
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private final SqsClient sqs = mock(SqsClient.class);
    private final JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();
    private final NotificationEventPublisher publisher = new NotificationEventPublisher(
            sqs,
            jsonMapper,
            Clock.fixed(NOW, ZoneOffset.UTC),
            "levddit-notifications"
    );

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void eventIsSentAfterCommitWithTypedNestedPayloadIncludingNullableSnapshot() throws Exception {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenReturn(GetQueueUrlResponse.builder().queueUrl("http://moto:5000/queue").build());
        TransactionSynchronizationManager.initSynchronization();

        publisher.publishAfterCommit(
                NotificationEventType.COMMENT_CREATED,
                new NotificationPayload.CommentCreated(9L, 42L, null, 13L, 43L, "ana")
        );

        verifyNoInteractions(sqs);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);

        ArgumentCaptor<SendMessageRequest> request = ArgumentCaptor.forClass(SendMessageRequest.class);
        verify(sqs).sendMessage(request.capture());
        assertThat(request.getValue().queueUrl()).isEqualTo("http://moto:5000/queue");
        var json = jsonMapper.readTree(request.getValue().messageBody());
        assertThatCode(() -> UUID.fromString(json.get("eventId").asText())).doesNotThrowAnyException();
        assertThat(json.get("type").asText()).isEqualTo("COMMENT_CREATED");
        assertThat(json.get("occurredAt").asText()).isEqualTo(NOW.toString());
        assertThat(json.get("payload").get("postId").asLong()).isEqualTo(9L);
        assertThat(json.get("payload").get("postAuthorId").asLong()).isEqualTo(42L);
        assertThat(json.get("payload").get("postTitle").isNull()).isTrue();
        assertThat(json.get("payload").get("commentId").asLong()).isEqualTo(13L);
        assertThat(json.get("payload").get("actorId").asLong()).isEqualTo(43L);
        assertThat(json.get("payload").get("actorUsername").asText()).isEqualTo("ana");
    }

    @Test
    void eventIsNotSentIfTransactionDoesNotCommit() {
        TransactionSynchronizationManager.initSynchronization();

        publisher.publishAfterCommit(
                NotificationEventType.POST_MILESTONE,
                new NotificationPayload.PostMilestone(9L, 42L, "Title", 10)
        );

        verifyNoInteractions(sqs);
    }

    @Test
    void invalidPayloadDoesNotEscapeAndBreakTheMainAction() {
        assertThatCode(() -> publisher.publishAfterCommit(
                NotificationEventType.POST_REMOVED,
                new NotificationPayload.CommentCreated(9L, 42L, null, 13L, 43L, "ana")
        )).doesNotThrowAnyException();

        verifyNoInteractions(sqs);
    }

    @Test
    void queueFailureDoesNotEscapeAndBreakTheMainAction() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenThrow(SqsException.builder().message("Moto unavailable").build());

        assertThatCode(() -> publisher.publishAfterCommit(
                NotificationEventType.POST_REMOVED,
                new NotificationPayload.PostRemoved(9L, 42L, null, 99L)
        )).doesNotThrowAnyException();
    }

    @Test
    void queueUrlIsLookedUpOnlyOnceAfterFirstSuccessfulLookup() {
        when(sqs.getQueueUrl(any(GetQueueUrlRequest.class)))
                .thenReturn(GetQueueUrlResponse.builder().queueUrl("http://moto:5000/queue").build());

        publisher.publishAfterCommit(
                NotificationEventType.POST_REMOVED,
                new NotificationPayload.PostRemoved(9L, 42L, null, 99L)
        );
        publisher.publishAfterCommit(
                NotificationEventType.COMMENT_REMOVED,
                new NotificationPayload.CommentRemoved(9L, 13L, 43L, "Title", 99L)
        );

        verify(sqs, times(1)).getQueueUrl(any(GetQueueUrlRequest.class));
        verify(sqs, times(2)).sendMessage(any(SendMessageRequest.class));
    }
}
