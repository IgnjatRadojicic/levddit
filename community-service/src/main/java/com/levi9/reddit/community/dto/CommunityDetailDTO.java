package com.levi9.reddit.community.dto;

import java.time.Instant;

public record CommunityDetailDTO(
        Long id,
        String name,
        String description,
        Long creatorId,
        int memberCount,
        Instant createdAt) {
}
