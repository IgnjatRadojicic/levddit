-- A sign-up's code goes out before any account exists (auth-service keeps it in pending_registrations), so that
-- email has no recipient user. Every other email still names one.
ALTER TABLE emails ALTER COLUMN recipient_id DROP NOT NULL;

ALTER TABLE emails DROP CONSTRAINT ck_emails_type;
ALTER TABLE emails ADD CONSTRAINT ck_emails_type
    CHECK (type IN ('USER_BANNED', 'USER_REGISTERED', 'EMAIL_VERIFICATION', 'REGISTRATION_VERIFICATION'));

ALTER TABLE emails ADD CONSTRAINT ck_emails_recipient
    CHECK (recipient_id IS NOT NULL OR type = 'REGISTRATION_VERIFICATION');
