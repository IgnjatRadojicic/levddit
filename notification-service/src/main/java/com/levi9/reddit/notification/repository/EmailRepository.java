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

    /** Whether the email for this event already went out. */
    public boolean isSent(UUID eventId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM emails WHERE event_id = :eventId)")
                .param("eventId", eventId)
                .query(Boolean.class)
                .single();
    }

    /** Records a sent email. A second record for the same event (two copies handled at once) is ignored. */
    public void recordSent(UUID eventId, long recipientId, EmailType type) {
        jdbc.sql("""
                        INSERT INTO emails (event_id, recipient_id, type) VALUES (:eventId, :recipientId, :type)
                        ON CONFLICT (event_id) DO NOTHING
                        """)
                .param("eventId", eventId)
                .param("recipientId", recipientId)
                .param("type", type.name())
                .update();
    }
}
