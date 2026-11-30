package com.levi9.reddit.auth.dto;

import java.time.Instant;

/**
 * Public identity only; account credentials and email are private.
 *
 * @param id the user's id, already public as {@code authorId} on every post; it lists their posts
 *           ({@code GET /api/posts?authorId=})
 */
public record PublicUserProfileDTO(Long id, String username, String firstName, String lastName, Instant createdAt) {}
