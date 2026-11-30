package com.levi9.reddit.community.dto;

import java.time.Instant;

/** {@code joined} is the caller's membership, always false for a visitor without a session. */
public record CommunityDetailDTO(
        Long id,
        String name,
        String description,
        Long creatorId,
        int memberCount,
        Instant createdAt,
        boolean joined) {
}
