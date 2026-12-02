package com.levi9.reddit.auth.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends a {@link NotificationEvent} only once the transaction that raised it has committed, so a ban or
 * registration that rolls back is never announced. Services raise events with Spring's
 * {@code ApplicationEventPublisher}; they never call the publisher directly.
 */
@Component
@RequiredArgsConstructor
class NotificationAfterCommitListener {
    private final NotificationPublisher publisher;

    // fallbackExecution: without a transaction there is nothing to roll back, so send at once. Without it, Spring
    // would silently drop an event raised outside a transaction.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void send(NotificationEvent<?> event) {
        publisher.publish(event);
    }
}
