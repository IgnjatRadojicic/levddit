// @vitest-environment jsdom
import { act, type ReactNode } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { NotificationProvider } from '@/features/notifications/NotificationContext'
import { NotificationsPage } from './NotificationsPage'

let container: HTMLDivElement
let root: Root

function render(element: ReactNode) {
  act(() => root.render(<MemoryRouter><NotificationProvider>{element}</NotificationProvider></MemoryRouter>))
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
})

afterEach(() => {
  act(() => root.unmount())
  container.remove()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('NotificationsPage', () => {
  it('updates the unread list and displays a popup for a simulated live notification', () => {
    render(<NotificationsPage />)
    expect(container.textContent).toContain('2 unread')
    expect(container.querySelector('li')?.className).not.toContain('bg-[color-mix')
    expect([...container.querySelectorAll('li')].some(item => item.className.includes('bg-[color-mix'))).toBe(true)
    expect(container.textContent).toContain('Page 1 of 2 · 10 notifications')

    clickButton('Next')
    expect(container.textContent).toContain('Page 2 of 2 · 10 notifications')

    clickButton('Send test notification')
    expect(container.textContent).toContain('3 unread')
    const popup = container.querySelector('[role="status"]')
    expect(popup?.textContent).toContain('New comment on your post')
    expect(popup?.className).toContain('top-[calc(var(--app-bar)+1rem)]')
    expect(popup?.className).toContain('animate-notification-in')

    clickButton('Mark all as read')
    expect(container.textContent).toContain('You’re all caught up.')
    clickButton('unread')
    expect(container.textContent).toContain('No unread notifications')
  })
})
