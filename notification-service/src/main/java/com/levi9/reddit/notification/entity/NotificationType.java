package com.levi9.reddit.notification.entity;

/**
 * The in-app notification types, stored by name in {@code notifications.type} and
 * {@code notification_preferences.type}. Only comments and milestones can be turned off.
 */
public enum NotificationType {
    COMMENT_CREATED,
    POST_REMOVED,
    COMMENT_REMOVED,
    POST_MILESTONE
}
