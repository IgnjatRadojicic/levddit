package com.levi9.reddit.community.dto;

/**
 * One community in a list. Deliberately small: the detail endpoint carries the rest.
 * The name is the community's identifier in URLs. {@code joined} is the caller's membership, always false
 * for a visitor without a session.
 */
public record CommunityDTO(String name, int memberCount, boolean joined) {
}
