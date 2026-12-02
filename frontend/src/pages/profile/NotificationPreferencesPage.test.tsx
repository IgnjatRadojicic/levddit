// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationProvider } from '@/features/notifications/NotificationContext'
import { NotificationPreferencesPage } from './NotificationPreferencesPage'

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

function render() {
  act(() => root.render(
    <QueryClientProvider client={client}>
      <MemoryRouter><NotificationProvider><NotificationPreferencesPage /></NotificationProvider></MemoryRouter>
    </QueryClientProvider>,
  ))
}

async function settle() {
  await act(async () => { await new Promise(resolve => setTimeout(resolve, 40)) })
}

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  api.getMe.mockReset().mockResolvedValue({ id: 7, username: 'reader', roles: ['USER'] })
  api.getUnreadNotificationCount.mockReset().mockResolvedValue({ count: 0 })
  api.getNotificationPreferences.mockReset().mockResolvedValue({ comments: false, milestones: true })
  api.updateNotificationPreferences.mockReset().mockImplementation(async prefs => prefs)
})

afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('NotificationPreferencesPage', () => {
  it('loads persisted preferences and saves a changed toggle', async () => {
    render()
    await settle()

    const comments = container.querySelector<HTMLInputElement>('input[aria-label="Comments on my posts"]')
    expect(comments?.checked).toBe(false)
    expect(container.textContent).toContain('Your preferences are saved to your account.')

    await act(async () => {
      comments?.click()
      await new Promise(resolve => setTimeout(resolve, 40))
    })

    expect(api.updateNotificationPreferences.mock.calls[0]?.[0]).toEqual({ comments: true, milestones: true })
  })

  it('lets the user retry a failed preference load', async () => {
    api.getNotificationPreferences
      .mockReset()
      .mockRejectedValueOnce(new Error('temporary failure'))
      .mockResolvedValue({ comments: false, milestones: true })
    render()
    await settle()

    expect(container.textContent).toContain('Preferences could not be loaded: temporary failure')
    const retry = [...container.querySelectorAll('button')].find(item => item.textContent?.trim() === 'Retry loading preferences')
    expect(retry).toBeDefined()

    await act(async () => {
      retry?.click()
      await new Promise(resolve => setTimeout(resolve, 40))
    })

    expect(api.getNotificationPreferences).toHaveBeenCalledTimes(2)
    expect(container.querySelector('[role="alert"]')).toBeNull()
    expect(container.querySelector<HTMLInputElement>('input[aria-label="Comments on my posts"]')?.checked).toBe(false)
  })

  it('keeps preferences retryable after a save failure', async () => {
    api.updateNotificationPreferences
      .mockReset()
      .mockRejectedValueOnce(new Error('temporary failure'))
      .mockImplementation(async prefs => prefs)
    render()
    await settle()

    const comments = container.querySelector<HTMLInputElement>('input[aria-label="Comments on my posts"]')
    await act(async () => {
      comments?.click()
      await new Promise(resolve => setTimeout(resolve, 40))
    })
    expect(container.textContent).toContain('Preferences could not be saved: temporary failure')
    expect(comments?.disabled).toBe(false)

    await act(async () => {
      comments?.click()
      await new Promise(resolve => setTimeout(resolve, 40))
    })
    expect(api.updateNotificationPreferences).toHaveBeenCalledTimes(2)
    expect(container.textContent).not.toContain('Preferences could not be saved')
  })
})
