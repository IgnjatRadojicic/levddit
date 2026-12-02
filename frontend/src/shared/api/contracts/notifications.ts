import type { Instant, PageResponse } from './common'

export interface NotificationItem {
  id: number
  title: string
  description: string
  createdAt: Instant
  read: boolean
  postId: number
}

export interface NotificationPreferences {
  comments: boolean
  milestones: boolean
}

export type NotificationPage = PageResponse<NotificationItem>

export interface UnreadCountResponse {
  count: number
}

export interface NotificationListParams {
  page?: number
  size?: number
  unreadOnly?: boolean
}
