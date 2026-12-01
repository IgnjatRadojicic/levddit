package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.entity.NotificationType;
import com.levi9.reddit.notification.event.CommentCreatedPayload;
import com.levi9.reddit.notification.event.CommentRemovedPayload;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.PostMilestonePayload;
import com.levi9.reddit.notification.event.PostRemovedPayload;
import com.levi9.reddit.notification.repository.NewNotification;
import com.levi9.reddit.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns one in-app event into at most one notification. Each method runs in one transaction: if anything fails, the
 * milestone record and the notification are both undone and the exception leaves the message on the queue for SQS
 * to deliver again. A repeated delivery of the same event adds nothing (unique event_id).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationRepository notifications;

    /** The post's author hears about a comment, unless it's their own or they turned comment notifications off. */
    @Transactional
    public void commentCreated(NotificationMessage message, CommentCreatedPayload payload) {
        long recipient = payload.postAuthorId();
        if (payload.actorId() == recipient) {
            log.debug("Skipped {}: comment on the author's own post", message.eventId());
            return;
        }
        if (notifications.isTurnedOff(recipient, NotificationType.COMMENT_CREATED)) {
            log.debug("Skipped {}: user {} turned comment notifications off", message.eventId(), recipient);
            return;
        }
        save(message, NewNotification.commentCreated(message.eventId(), recipient, payload.postId(),
                payload.commentId(), payload.postTitle(), payload.actorUsername(), message.occurredAt()));
    }

    /** The author hears that someone else removed their post. Can't be turned off. */
    @Transactional
    public void postRemoved(NotificationMessage message, PostRemovedPayload payload) {
        long recipient = payload.postAuthorId();
        if (payload.removedBy() == recipient) {
            log.debug("Skipped {}: the author removed their own post", message.eventId());
            return;
        }
        save(message, NewNotification.postRemoved(message.eventId(), recipient, payload.postId(),
                payload.postTitle(), message.occurredAt()));
    }

    /** The author hears that someone else removed their comment. Can't be turned off. */
    @Transactional
    public void commentRemoved(NotificationMessage message, CommentRemovedPayload payload) {
        long recipient = payload.commentAuthorId();
        if (payload.removedBy() == recipient) {
            log.debug("Skipped {}: the author removed their own comment", message.eventId());
            return;
        }
        save(message, NewNotification.commentRemoved(message.eventId(), recipient, payload.postId(),
                payload.commentId(), payload.postTitle(), message.occurredAt()));
    }

    /**
     * The post's author hears about each milestone once per post. The milestone is recorded even when the author
     * turned milestones off, so turning them back on never replays one already reached.
     */
    @Transactional
    public void postMilestone(NotificationMessage message, PostMilestonePayload payload) {
        long recipient = payload.postAuthorId();
        if (!notifications.recordMilestoneIfNew(payload.postId(), payload.milestone(), message.occurredAt())) {
            log.debug("Skipped {}: post {} already reached {}", message.eventId(), payload.postId(), payload.milestone());
            return;
        }
        if (notifications.isTurnedOff(recipient, NotificationType.POST_MILESTONE)) {
            log.debug("Skipped {}: user {} turned milestone notifications off", message.eventId(), recipient);
            return;
        }
        save(message, NewNotification.postMilestone(message.eventId(), recipient, payload.postId(),
                payload.postTitle(), payload.milestone(), message.occurredAt()));
    }

    private void save(NotificationMessage message, NewNotification notification) {
        if (notifications.insertIfNew(notification)) {
            log.info("Saved {} {} for user {}", notification.type(), message.eventId(), notification.recipientId());
        } else {
            log.info("Already handled {} {}: repeated delivery", notification.type(), message.eventId());
        }
    }
}
