// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/shared/api/errors'
import { AdminLayout } from './AdminLayout'

const request = vi.hoisted(() => vi.fn())
vi.mock('@/shared/api/http', () => ({ http: request }))
vi.mock('@/features/users/useCurrentUser', () => ({ useCurrentUser: () => ({ user: { roles: ['ADMIN'] }, loading: false }) }))
let container: HTMLDivElement
let root: Root

beforeEach(() => {
  vi.useFakeTimers()
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  request.mockReset()
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
})
afterEach(() => {
  act(() => root.unmount())
  container.remove()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
async function mount() {
  await act(async () => root.render(<MemoryRouter initialEntries={['/admin-app/users?status=banned']}><Routes><Route path="/admin-app" element={<AdminLayout />}><Route path="users" element={<p>Protected content</p>} /></Route></Routes></MemoryRouter>))
}

describe('admin CDN access', () => {
  it('renews before expiry and again when the tab is resumed', async () => {
    request.mockImplementation(async () => ({ expiresAt: Date.now() + 300000 }))
    await mount()
    expect(request).toHaveBeenCalledWith('/admin/access', { method: 'POST' })
    await act(async () => { await vi.advanceTimersByTimeAsync(240000) })
    expect(request).toHaveBeenCalledTimes(2)
    await act(async () => { window.dispatchEvent(new Event('focus')) })
    expect(request).toHaveBeenCalledTimes(3)
  })
  it('hides protected pages and preserves the destination when authorization is lost', async () => {
    request.mockRejectedValue(new ApiError({ status: 404 }))
    await mount()
    expect(container.textContent).not.toContain('Protected content')
    expect(container.textContent).toContain('Administrator access ended')
    expect(container.querySelector('a')?.getAttribute('href')).toBe('/admin/users?status=banned')
  })
  it('retries temporary errors without treating them as lost authorization', async () => {
    request.mockRejectedValueOnce(new Error('offline')).mockImplementation(async () => ({ expiresAt: Date.now() + 300000 }))
    await mount()
    expect(container.textContent).toContain('Protected content')
    await act(async () => { await vi.advanceTimersByTimeAsync(30000) })
    expect(request).toHaveBeenCalledTimes(2)
  })
})
