package com.levi9.reddit.auth.dto;

/** A user's address for service-to-service use (notification-service's emails). Never returned on a public route. */
public record InternalUserDTO(Long id, String username, String email) {}
