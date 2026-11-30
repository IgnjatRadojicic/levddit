package com.levi9.reddit.post.dto;

import java.time.Instant;

/**
 * @param myVote the caller's own vote, 1 or -1; null when logged out or when they have not voted
 */
public record CommentDTO(
        Long id,
        Long postId,
        Long authorId,
        String authorUsername,
        String content,
        int score,
        Instant createdAt,
        Short myVote) {
}
