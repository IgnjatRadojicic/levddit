-- One row per email that went out: the ban notice and the welcome email (#231). Its only job is to stop a second
-- send when SQS delivers the same event again. Failures are not stored: temporary ones go back to SQS and end in the
-- dead-letter queue, hopeless ones (address rejected, user deleted) are logged.
CREATE TABLE emails (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id     UUID         NOT NULL,           -- the producer's eventId: one email per event
    recipient_id BIGINT       NOT NULL,           -- user in auth-service: no FK across services; no address stored
    type         VARCHAR(30)  NOT NULL,
    sent_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ux_emails_event_id UNIQUE (event_id),
    CONSTRAINT ck_emails_type CHECK (type IN ('USER_BANNED', 'USER_REGISTERED'))
);
