-- Older comments could be inserted without updating the denormalized count.
UPDATE posts p
SET comment_count = (SELECT count(*) FROM comments c WHERE c.post_id = p.id AND c.removed_at IS NULL);
