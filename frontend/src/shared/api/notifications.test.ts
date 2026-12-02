import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getNotificationPreferences,
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  updateNotificationPreferences,
} from './notifications'

const fetchMock = vi.fn<typeof fetch>()

beforeEach(() => {
  vi.stubGlobal('fetch', fetchMock)
  fetchMock.mockResolvedValue(new Response(null, { status: 204 }))
})

afterEach(() => {
  fetchMock.mockReset()
  vi.unstubAllGlobals()
})

describe('notification API', () => {
  it('lists pages and supports unread-only server filtering', async () => {
    await listNotifications({ page: 1, size: 5 })
    await listNotifications({ page: 0, size: 5, unreadOnly: true })

    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      '/api/notifications?page=1&size=5',
      '/api/notifications?page=0&size=5&unreadOnly=true',
    ])
  })

  it('reads the unread count and preferences', async () => {
    fetchMock.mockResolvedValueOnce(new Response('{"count":4}', {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))
    fetchMock.mockResolvedValueOnce(new Response('{"comments":true,"milestones":false}', {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))

    await expect(getUnreadNotificationCount()).resolves.toEqual({ count: 4 })
    await expect(getNotificationPreferences()).resolves.toEqual({ comments: true, milestones: false })
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      '/api/notifications/unread-count',
      '/api/notifications/preferences',
    ])
  })

  it('sends CSRF-protected read and preference writes', async () => {
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
    await markNotificationRead(42)
    await markAllNotificationsRead()
    await updateNotificationPreferences({ comments: false, milestones: true })

    expect(fetchMock.mock.calls.map(([url, init]) => [url, init?.method])).toEqual([
      ['/api/notifications/42/read', 'PATCH'],
      ['/api/notifications/read-all', 'POST'],
      ['/api/notifications/preferences', 'PUT'],
    ])
    expect(fetchMock.mock.calls.map(([, init]) => new Headers(init?.headers).get('X-XSRF-TOKEN')))
      .toEqual(['gateway-token', 'gateway-token', 'gateway-token'])
    expect(fetchMock.mock.calls[2]?.[1]?.body).toBe('{"comments":false,"milestones":true}')
  })
})
