ALTER TABLE users
    ADD COLUMN is_verified BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN verification_code_hash VARCHAR(60),
    ADD COLUMN verification_expires_at TIMESTAMPTZ,
    ADD COLUMN verification_attempts INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN verification_welcome BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE users
    ADD CONSTRAINT ck_users_verification_code
        CHECK ((verification_code_hash IS NULL) = (verification_expires_at IS NULL));
