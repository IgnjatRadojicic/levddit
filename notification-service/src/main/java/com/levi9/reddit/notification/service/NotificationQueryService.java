package com.levi9.reddit.notification.service;

import com.levi9.reddit.notification.dto.NotificationDTO;
import com.levi9.reddit.notification.dto.NotificationPreferencesDTO;
import com.levi9.reddit.notification.dto.PageDTO;
import com.levi9.reddit.notification.dto.UnreadCountDTO;
import com.levi9.reddit.notification.dto.UpdateNotificationPreferencesRequest;
import com.levi9.reddit.notification.entity.NotificationType;
import com.levi9.reddit.notification.exception.ErrorType;
import com.levi9.reddit.notification.exception.NotFoundException;
import com.levi9.reddit.notification.repository.NotificationRepository;
import com.levi9.reddit.notification.repository.StoredNotification;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationQueryService {
    private final NotificationRepository notifications;

    @Transactional(readOnly = true)
    public PageDTO<NotificationDTO> list(long userId, int page, int size, boolean unreadOnly) {
        List<NotificationDTO> content = notifications.findPage(userId, page, size, unreadOnly).stream()
                .map(NotificationQueryService::toDto)
                .toList();
        long totalElements = notifications.countForUser(userId, unreadOnly);
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageDTO<>(content, page, size, totalElements, totalPages);
    }

    @Transactional(readOnly = true)
    public UnreadCountDTO unreadCount(long userId) {
        return new UnreadCountDTO(notifications.countUnreadForUser(userId));
    }

    @Transactional
    public void markRead(long userId, long notificationId) {
        if (!notifications.markRead(userId, notificationId)) {
            throw new NotFoundException(ErrorType.NOTIFICATION_NOT_FOUND, "Notification not found");
        }
    }

    @Transactional
    public void markAllRead(long userId) {
        notifications.markAllRead(userId);
    }

    @Transactional(readOnly = true)
    public NotificationPreferencesDTO preferences(long userId) {
        return new NotificationPreferencesDTO(
                notifications.preferenceEnabled(userId, NotificationType.COMMENT_CREATED),
                notifications.preferenceEnabled(userId, NotificationType.POST_MILESTONE));
    }

    @Transactional
    public NotificationPreferencesDTO updatePreferences(long userId, UpdateNotificationPreferencesRequest request) {
        notifications.savePreference(userId, NotificationType.COMMENT_CREATED, request.comments());
        notifications.savePreference(userId, NotificationType.POST_MILESTONE, request.milestones());
        return preferences(userId);
    }

    private static NotificationDTO toDto(StoredNotification notification) {
        String title;
        String description;
        switch (notification.type()) {
            case COMMENT_CREATED -> {
                title = "New comment on your post";
                description = notification.actorUsername() + " commented on “" + notification.postTitle() + "”.";
            }
            case POST_REMOVED -> {
                title = "Your post was removed";
                description = "“" + notification.postTitle() + "” was removed by a moderator.";
            }
            case COMMENT_REMOVED -> {
                title = "Your comment was removed";
                description = "A comment on “" + notification.postTitle() + "” was removed.";
            }
            case POST_MILESTONE -> {
                int milestone = notification.milestone();
                title = "Your post reached " + milestone + (milestone == 1 ? " upvote" : " upvotes");
                description = "“" + notification.postTitle() + "” reached an upvote milestone.";
            }
            default -> throw new IllegalStateException("Unsupported in-app notification type: " + notification.type());
        }
        return new NotificationDTO(notification.id(), title, description, notification.createdAt(),
                notification.read(), notification.postId());
    }
}
