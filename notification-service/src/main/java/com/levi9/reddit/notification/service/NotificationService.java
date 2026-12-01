package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.event.CommentCreatedPayload;
import com.levi9.reddit.notification.event.CommentRemovedPayload;
import com.levi9.reddit.notification.event.NotificationMessage;
import com.levi9.reddit.notification.event.PostMilestonePayload;
import com.levi9.reddit.notification.event.PostRemovedPayload;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Turns one in-app event into at most one notification. Placeholder: the rules and the saving come in #230 step 4.
 */
@Slf4j
@Service
public class NotificationService {

    public void commentCreated(NotificationMessage message, CommentCreatedPayload payload) {
        log.info("COMMENT_CREATED {} on post {}", message.eventId(), payload.postId());
    }

    public void postRemoved(NotificationMessage message, PostRemovedPayload payload) {
        log.info("POST_REMOVED {} for post {}", message.eventId(), payload.postId());
    }

    public void commentRemoved(NotificationMessage message, CommentRemovedPayload payload) {
        log.info("COMMENT_REMOVED {} for comment {}", message.eventId(), payload.commentId());
    }

    public void postMilestone(NotificationMessage message, PostMilestonePayload payload) {
        log.info("POST_MILESTONE {} for post {} at {}", message.eventId(), payload.postId(), payload.milestone());
    }
}
