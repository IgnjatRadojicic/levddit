-- Public sign-ups wait here until their email code is entered. Only then is a users row created, so users only ever
-- holds real accounts and an abandoned or mistyped sign-up blocks nobody.
-- Each form submission is its own row (one address may have several), and only the browser that submitted it can
-- confirm it: its auth-service session holds the row's id. So a code sent to an inbox can never confirm a form someone
-- else filled in. A row lives an hour (past the 30-minute session it belongs to), each code 15 minutes.
CREATE TABLE pending_registrations (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username        VARCHAR(30)  NOT NULL,
    email           VARCHAR(254) NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    first_name      VARCHAR(50)  NOT NULL,
    last_name       VARCHAR(50)  NOT NULL,
    code_hash       VARCHAR(60),
    code_expires_at TIMESTAMPTZ,
    attempts        INTEGER      NOT NULL DEFAULT 0,
    expires_at      TIMESTAMPTZ  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_pending_registrations_code CHECK ((code_hash IS NULL) = (code_expires_at IS NULL))
);

-- A pending username is held until its row expires. Addresses are not unique here: see above.
CREATE UNIQUE INDEX ux_pending_registrations_username_lower ON pending_registrations (lower(username));
CREATE INDEX ix_pending_registrations_email_lower ON pending_registrations (lower(email));
CREATE INDEX ix_pending_registrations_expires_at ON pending_registrations (expires_at);

-- Public sign-ups from before this table that were never confirmed. Only they have verification_welcome set: an email
-- change sets it false and a confirmation clears it. They could never log in, so nothing references them.
-- The column itself is dropped in a later release, once no running task still reads it.
DELETE FROM users WHERE NOT is_verified AND verification_welcome;
