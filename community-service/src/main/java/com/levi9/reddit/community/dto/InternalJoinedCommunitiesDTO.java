package com.levi9.reddit.community.dto;

import java.util.List;

/** The ids of the active communities a user has joined, for post-service's following feed. */
public record InternalJoinedCommunitiesDTO(List<Long> communityIds) {
}
