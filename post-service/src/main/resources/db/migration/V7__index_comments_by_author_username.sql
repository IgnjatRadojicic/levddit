-- Karma sums a user's comment scores by username, ignoring case, like the posts index in V4.
-- Without it every karma lookup scans the whole comments table.
CREATE INDEX ix_comments_author_username ON comments (lower(author_username));
