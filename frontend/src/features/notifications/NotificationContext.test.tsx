// @vitest-environment jsdom
import { act, type ReactNode } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationProvider, useNotifications } from './NotificationContext'

const api = vi.hoisted(() => ({
  getMe: vi.fn(),
  getNotificationPreferences: vi.fn(),
  getUnreadNotificationCount: vi.fn(),
}))

vi.mock('@/shared/api/auth', () => ({ getMe: api.getMe }))
vi.mock('@/shared/api/notifications', () => ({
  getNotificationPreferences: api.getNotificationPreferences,
  getUnreadNotificationCount: api.getUnreadNotificationCount,
}))

function UnreadCount() {
  const { unreadCount } = useNotifications()
  return <span>{unreadCount ?? 'unset'}</span>
}

let container: HTMLDivElement
let root: Root
let client: QueryClient
let unreadCount: number

function render(element: ReactNode) {
  act(() => root.render(
    <QueryClientProvider client={client}>
      <NotificationProvider>{element}</NotificationProvider>
    </QueryClientProvider>,
  ))
}

async function flush() {
  await act(async () => {
    for (let attempt = 0; attempt < 5; attempt++) {
      await Promise.resolve()
      await vi.advanceTimersByTimeAsync(0)
    }
  })
}

beforeEach(() => {
  vi.useFakeTimers()
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  unreadCount = 2
  api.getMe.mockReset().mockResolvedValue({ id: 7, username: 'reader', roles: ['USER'] })
  api.getUnreadNotificationCount.mockReset().mockImplementation(async () => ({ count: unreadCount }))
  api.getNotificationPreferences.mockReset().mockResolvedValue({ comments: true, milestones: true })
})

afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('NotificationProvider unread-count polling', () => {
  it('refetches the unread count every 30 seconds when authenticated', async () => {
    render(<UnreadCount />)
    await flush()

    expect(api.getUnreadNotificationCount).toHaveBeenCalledTimes(1)

    await act(async () => { await vi.advanceTimersByTimeAsync(30_000) })

    expect(api.getUnreadNotificationCount).toHaveBeenCalledTimes(2)
  })

  it('does not fetch or poll the unread count when unauthenticated', async () => {
    api.getMe.mockResolvedValue(null)
    render(<UnreadCount />)
    await flush()

    expect(api.getUnreadNotificationCount).not.toHaveBeenCalled()

    await act(async () => { await vi.advanceTimersByTimeAsync(30_000) })

    expect(api.getUnreadNotificationCount).not.toHaveBeenCalled()
  })

  it('shows a generic popup for an increase after polling and dismisses it automatically', async () => {
    render(<UnreadCount />)
    await flush()

    expect(container.querySelector('[role="status"]')).toBeNull()
    unreadCount = 5

    await act(async () => { await vi.advanceTimersByTimeAsync(30_000) })
    await act(async () => { await vi.advanceTimersByTimeAsync(100) })

    expect(api.getUnreadNotificationCount).toHaveBeenCalledTimes(2)
    expect(container.querySelector('[role="status"]')?.textContent).toContain('You have 3 new notifications')

    await act(async () => { await vi.advanceTimersByTimeAsync(6_000) })

    expect(container.querySelector('[role="status"]')).toBeNull()
  })

  it('does not show a popup when the unread count decreases', async () => {
    render(<UnreadCount />)
    await flush()
    unreadCount = 1

    await act(async () => { await vi.advanceTimersByTimeAsync(30_000) })
    await act(async () => { await vi.advanceTimersByTimeAsync(100) })

    expect(container.querySelector('[role="status"]')).toBeNull()
  })
})
