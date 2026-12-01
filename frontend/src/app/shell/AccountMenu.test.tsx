// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MeResponse } from '@/shared/api/contracts/auth'
import { initializeTheme } from '@/shared/theme/useTheme'
import { AccountMenu } from './AccountMenu'

const user: MeResponse = { id: 1, username: 'demo', roles: ['USER'] }
let container: HTMLDivElement
let root: Root
let client: QueryClient
let stopTheme: () => void

function render() {
  act(() => root.render(
    <QueryClientProvider client={client}>
      <MemoryRouter><AccountMenu user={user} /></MemoryRouter>
    </QueryClientProvider>,
  ))
}
function openMenu() {
  act(() => container.querySelector<HTMLButtonElement>('button[aria-expanded]')!.click())
}
function themeSwitch() {
  return container.querySelector<HTMLButtonElement>('button[role="switch"]')!
}

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  localStorage.clear()
  delete document.documentElement.dataset.theme
  stopTheme = initializeTheme()
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient()
})
afterEach(() => {
  act(() => root.unmount())
  stopTheme()
  container.remove()
  client.clear()
  localStorage.clear()
  delete document.documentElement.dataset.theme
  vi.unstubAllGlobals()
})

describe('account menu theme switch', () => {
  it('defaults to dark and persists the selected light theme across a menu remount', () => {
    render()
    openMenu()
    expect(themeSwitch().textContent).toContain('Dark mode')
    expect(themeSwitch().getAttribute('aria-checked')).toBe('true')
    expect(container.textContent).toContain('Log out')

    act(() => themeSwitch().click())
    expect(themeSwitch().getAttribute('aria-checked')).toBe('false')
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(localStorage.getItem('levddit-theme')).toBe('light')

    act(() => root.unmount())
    root = createRoot(container)
    render()
    openMenu()
    expect(themeSwitch().getAttribute('aria-checked')).toBe('false')
    act(() => themeSwitch().click())
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(localStorage.getItem('levddit-theme')).toBe('dark')
  })

  it('updates the switch when another tab changes the theme', () => {
    render()
    openMenu()
    act(() => window.dispatchEvent(new StorageEvent('storage', { key: 'levddit-theme', newValue: 'light' })))
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(themeSwitch().getAttribute('aria-checked')).toBe('false')
    act(() => window.dispatchEvent(new StorageEvent('storage', { key: 'levddit-theme', newValue: null })))
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(themeSwitch().getAttribute('aria-checked')).toBe('true')
  })
})
