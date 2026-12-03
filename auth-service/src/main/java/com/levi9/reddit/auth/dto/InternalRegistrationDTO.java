package com.levi9.reddit.auth.dto;

/** Where to send a pending sign-up its code (notification-service). Never returned on a public route. */
public record InternalRegistrationDTO(Long id, String username, String email) {}
