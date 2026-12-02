package com.levi9.reddit.notification.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateNotificationPreferencesRequest(
        @NotNull Boolean comments,
        @NotNull Boolean milestones) {
}
