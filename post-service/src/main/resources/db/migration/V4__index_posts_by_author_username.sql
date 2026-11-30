-- A profile page lists a user's posts by username, ignoring case, newest first.
CREATE INDEX ix_posts_author_username ON posts (lower(author_username), created_at DESC);
