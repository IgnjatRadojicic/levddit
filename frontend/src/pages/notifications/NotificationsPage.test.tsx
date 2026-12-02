// @vitest-environment jsdom
import { act, type ReactNode } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { NotificationItem } from '@/shared/api/contracts/notifications'
import { NotificationProvider } from '@/features/notifications/NotificationContext'
import { NotificationsPage } from './NotificationsPage'

const api = vi.hoisted(() => ({
  getMe: vi.fn(),
  listNotifications: vi.fn(),
  getUnreadNotificationCount: vi.fn(),
  getNotificationPreferences: vi.fn(),
  markNotificationRead: vi.fn(),
  markAllNotificationsRead: vi.fn(),
  updateNotificationPreferences: vi.fn(),
}))

vi.mock('@/shared/api/auth', () => ({ getMe: api.getMe }))
vi.mock('@/shared/api/notifications', () => ({
  listNotifications: api.listNotifications,
  getUnreadNotificationCount: api.getUnreadNotificationCount,
  getNotificationPreferences: api.getNotificationPreferences,
  markNotificationRead: api.markNotificationRead,
  markAllNotificationsRead: api.markAllNotificationsRead,
  updateNotificationPreferences: api.updateNotificationPreferences,
}))

let container: HTMLDivElement
let root: Root
let client: QueryClient
let items: NotificationItem[]

function render(element: ReactNode) {
  act(() => root.render(
    <QueryClientProvider client={client}>
      <MemoryRouter><NotificationProvider>{element}</NotificationProvider></MemoryRouter>
    </QueryClientProvider>,
  ))
}

async function settle() {
  await act(async () => { await new Promise(resolve => setTimeout(resolve, 40)) })
}

function clickButton(label: string) {
  const button = [...container.querySelectorAll('button')].find(item => item.textContent?.trim() === label)
  if (!button) throw new Error(`Missing button ${label}`)
  act(() => button.dispatchEvent(new MouseEvent('click', { bubbles: true })))
}

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 0 }, mutations: { retry: false } } })
  items = Array.from({ length: 6 }, (_, index) => ({
    id: index + 1,
    title: index === 1 ? 'Your post reached 10 upvotes' : 'New comment on your post',
    description: `Notification ${index + 1}`,
    createdAt: new Date(Date.now() - index * 60_000).toISOString(),
    read: index > 1,
    postId: 3,
  }))
  api.getMe.mockReset().mockResolvedValue({ id: 7, username: 'reader', roles: ['USER'] })
  api.getUnreadNotificationCount.mockReset().mockImplementation(async () => ({
    count: items.filter(item => !item.read).length,
  }))
  api.getNotificationPreferences.mockReset().mockResolvedValue({ comments: true, milestones: true })
  api.listNotifications.mockReset().mockImplementation(async ({ page = 0, size = 20, unreadOnly = false }) => {
    const filtered = unreadOnly ? items.filter(item => !item.read) : items
    return {
      content: filtered.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: filtered.length,
      totalPages: Math.ceil(filtered.length / size),
    }
  })
  api.markNotificationRead.mockReset().mockImplementation(async (id: number) => {
    items = items.map(item => item.id === id ? { ...item, read: true } : item)
  })
  api.markAllNotificationsRead.mockReset().mockImplementation(async () => {
    items = items.map(item => ({ ...item, read: true }))
  })
  api.updateNotificationPreferences.mockReset().mockImplementation(async prefs => prefs)
})

afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('NotificationsPage', () => {
  it('loads backend pages and unread-filtered pages, then refreshes after marking all read', async () => {
    render(<NotificationsPage />)
    await settle()

    expect(container.textContent).toContain('2 unread')
    expect(container.querySelectorAll('[aria-label="Unread"]')).toHaveLength(2)
    expect(container.textContent).toContain('Page 1 of 2 · 6 notifications')

    clickButton('Next')
    await settle()
    expect(container.textContent).toContain('Page 2 of 2 · 6 notifications')

    clickButton('unread')
    await settle()
    expect(api.listNotifications).toHaveBeenCalledWith({ page: 0, size: 5, unreadOnly: true })
    expect(container.querySelectorAll('[aria-label="Unread"]')).toHaveLength(2)

    clickButton('Mark all as read')
    await settle()
    expect(container.textContent).toContain('You’re all caught up.')
    expect(container.textContent).toContain('No unread notifications')
  })

  it('marks a notification read and refreshes the unread count', async () => {
    render(<NotificationsPage />)
    await settle()

    clickButton('Mark as read')
    await settle()

    expect(api.markNotificationRead.mock.calls[0]?.[0]).toBe(1)
    expect(container.textContent).toContain('1 unread')
  })

  it('clears a failed read error when a later read-all action succeeds', async () => {
    api.markNotificationRead.mockRejectedValueOnce(new Error('read failed'))
    render(<NotificationsPage />)
    await settle()

    clickButton('Mark as read')
    await settle()
    expect(container.textContent).toContain('read failed')

    clickButton('Mark all as read')
    await settle()
    expect(container.querySelector('[role="alert"]')).toBeNull()
    expect(container.textContent).toContain('You’re all caught up.')
  })
})
