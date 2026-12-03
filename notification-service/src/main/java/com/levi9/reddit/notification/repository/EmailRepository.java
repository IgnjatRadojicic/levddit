package com.levi9.reddit.notification.repository;

import com.levi9.reddit.notification.entity.EmailType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/** The record of emails that went out, one row per event: what stops a repeated SQS delivery from sending again. */
@Repository
@RequiredArgsConstructor
public class EmailRepository {
    private final JdbcClient jdbc;

    /**
     * Claims the email for this event: true if this caller inserted the row and may send, false if the email already
     * went out. Must run in the transaction that also sends. While that transaction is open, a second claim for the
     * same event waits on the unique index, then gets false if the first committed (sent) or true if it rolled back
     * (not sent). Two copies of one message therefore never both reach SES. The recipient is null only for a sign-up's
     * code, which has no account yet.
     */
    public boolean claim(UUID eventId, Long recipientId, EmailType type) {
        int inserted = jdbc.sql("""
                        INSERT INTO emails (event_id, recipient_id, type) VALUES (:eventId, :recipientId, :type)
                        ON CONFLICT (event_id) DO NOTHING
                        """)
                .param("eventId", eventId)
                .param("recipientId", recipientId)
                .param("type", type.name())
                .update();
        return inserted == 1;
    }
}
