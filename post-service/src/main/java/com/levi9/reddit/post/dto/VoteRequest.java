package com.levi9.reddit.post.dto;

import jakarta.validation.constraints.NotNull;

/**
 * The body of the post and comment vote PUT endpoints. The value itself is checked in the service so an out-of-range
 * number gets the same 422 problem detail as any other broken business rule.
 */
public record VoteRequest(@NotNull Short value) {}
