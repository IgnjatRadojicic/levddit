-- A durable per-community barrier. Post creation and shutdown lock the same row, so a post cannot be inserted
-- after shutdown's bulk removal has committed. closed_at stays null until the community is shut down.
CREATE TABLE community_post_barriers (
    community_id BIGINT PRIMARY KEY,      -- community in community-service: no FK across services
    closed_at    TIMESTAMPTZ,
    closed_by    BIGINT,                  -- admin who shut the community down
    CONSTRAINT ck_community_post_barrier_closed CHECK ((closed_at IS NULL) = (closed_by IS NULL))
);
