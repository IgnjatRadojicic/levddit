-- The bell: one row per in-app notification. Every in-app type is about a post. Email events (USER_BANNED,
-- USER_REGISTERED) never land here: they are sent while their SQS message is held and recorded separately (#231).
CREATE TABLE notifications (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id       UUID         NOT NULL,          -- the producer's eventId: a repeated delivery is skipped
    recipient_id   BIGINT       NOT NULL,          -- user in auth-service: no FK across services
    type           VARCHAR(30)  NOT NULL,
    post_id        BIGINT       NOT NULL,          -- post in post-service: no FK across services
    comment_id     BIGINT,                         -- COMMENT_CREATED and COMMENT_REMOVED only
    post_title     VARCHAR(300) NOT NULL,          -- snapshot at the time of the event
    actor_username VARCHAR(30),                    -- who commented; snapshot
    milestone      INT,                            -- POST_MILESTONE only
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    read_at        TIMESTAMPTZ,                    -- null = unread
    CONSTRAINT ux_notifications_event_id UNIQUE (event_id),
    CONSTRAINT ck_notifications_type CHECK (type IN ('COMMENT_CREATED', 'POST_REMOVED', 'COMMENT_REMOVED',
                                                     'POST_MILESTONE'))
);

-- A user's newest notifications, and the unread count for the badge.
CREATE INDEX ix_notifications_recipient_created ON notifications (recipient_id, created_at DESC);
CREATE INDEX ix_notifications_recipient_unread  ON notifications (recipient_id) WHERE read_at IS NULL;

-- Each post reaches each upvote milestone once, however often votes go back and forth.
CREATE TABLE post_milestones (
    post_id    BIGINT      NOT NULL,               -- post in post-service: no FK across services
    milestone  INT         NOT NULL,
    reached_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (post_id, milestone)
);

-- What a user turned off. No row means on, so a new user needs no rows at all.
CREATE TABLE notification_preferences (
    user_id BIGINT      NOT NULL,               -- user in auth-service: no FK across services
    type    VARCHAR(30) NOT NULL,
    enabled BOOLEAN     NOT NULL,
    PRIMARY KEY (user_id, type),
    CONSTRAINT ck_notification_preferences_type CHECK (type IN ('COMMENT_CREATED', 'POST_MILESTONE'))
);
