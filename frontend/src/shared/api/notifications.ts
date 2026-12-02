import type {
  NotificationListParams,
  NotificationPage,
  NotificationPreferences,
  UnreadCountResponse,
} from './contracts/notifications'
import { http } from './http'

export function listNotifications(params: NotificationListParams = {}): Promise<NotificationPage> {
  return http<NotificationPage>('/api/notifications', {
    query: { page: params.page, size: params.size, unreadOnly: params.unreadOnly || undefined },
  })
}

export function getUnreadNotificationCount(): Promise<UnreadCountResponse> {
  return http<UnreadCountResponse>('/api/notifications/unread-count')
}

export function markNotificationRead(id: number): Promise<void> {
  return http<void>(`/api/notifications/${id}/read`, { method: 'PATCH' })
}

export function markAllNotificationsRead(): Promise<void> {
  return http<void>('/api/notifications/read-all', { method: 'POST' })
}

export function getNotificationPreferences(): Promise<NotificationPreferences> {
  return http<NotificationPreferences>('/api/notifications/preferences')
}

export function updateNotificationPreferences(
  preferences: NotificationPreferences,
): Promise<NotificationPreferences> {
  return http<NotificationPreferences>('/api/notifications/preferences', {
    method: 'PUT',
    body: preferences,
  })
}
