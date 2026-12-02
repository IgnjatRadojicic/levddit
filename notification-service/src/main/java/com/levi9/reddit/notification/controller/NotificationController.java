package com.levi9.reddit.notification.controller;

import com.levi9.reddit.notification.dto.NotificationPreferencesDTO;
import com.levi9.reddit.notification.dto.NotificationDTO;
import com.levi9.reddit.notification.dto.PageDTO;
import com.levi9.reddit.notification.dto.UnreadCountDTO;
import com.levi9.reddit.notification.dto.UpdateNotificationPreferencesRequest;
import com.levi9.reddit.notification.service.NotificationQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@Validated
public class NotificationController {
    private final NotificationQueryService notifications;

    @GetMapping
    public PageDTO<NotificationDTO> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @AuthenticationPrincipal Jwt jwt) {
        return notifications.list(userId(jwt), page, size, unreadOnly);
    }

    @GetMapping("/unread-count")
    public UnreadCountDTO unreadCount(@AuthenticationPrincipal Jwt jwt) {
        return notifications.unreadCount(userId(jwt));
    }

    @PatchMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable @Min(1) long id, @AuthenticationPrincipal Jwt jwt) {
        notifications.markRead(userId(jwt), id);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead(@AuthenticationPrincipal Jwt jwt) {
        notifications.markAllRead(userId(jwt));
    }

    @GetMapping("/preferences")
    public NotificationPreferencesDTO preferences(@AuthenticationPrincipal Jwt jwt) {
        return notifications.preferences(userId(jwt));
    }

    @PutMapping("/preferences")
    public NotificationPreferencesDTO updatePreferences(
            @Valid @RequestBody UpdateNotificationPreferencesRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return notifications.updatePreferences(userId(jwt), request);
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
