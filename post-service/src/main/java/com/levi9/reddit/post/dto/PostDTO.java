package com.levi9.reddit.post.dto;

import java.time.Instant;
import java.util.List;

/**
 * @param communityName the community's name when the post was written (names never change); null on posts
 *                      created before the name was stored
 * @param images        up to three, in upload order; empty (never null) for a post without images
 * @param myVote        the caller's own vote, 1 or -1; null when the caller is logged out or hasn't voted
 */
public record PostDTO(
        Long id,
        String title,
        String content,
        Long authorId,
        String authorUsername,
        Long communityId,
        String communityName,
        int score,
        int commentCount,
        Instant createdAt,
        Instant updatedAt,
        List<PostImageDTO> images,
        Short myVote) {

    public PostDTO {
        images = images == null ? List.of() : List.copyOf(images);
    }

    /** A response with no known viewer, e.g. a post just created by the caller (who cannot vote on it). */
    public PostDTO(Long id, String title, String content, Long authorId, String authorUsername, Long communityId,
                   String communityName, int score, int commentCount, Instant createdAt, Instant updatedAt,
                   List<PostImageDTO> images) {
        this(id, title, content, authorId, authorUsername, communityId, communityName, score, commentCount,
                createdAt, updatedAt, images, null);
    }
}
