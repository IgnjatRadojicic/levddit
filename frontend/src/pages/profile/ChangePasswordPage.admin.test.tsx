// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { queryKeys } from '@/shared/api/queryKeys'
import { ChangePasswordPage } from './ChangePasswordPage'

vi.mock('@/shared/api/users', () => ({ changePassword: vi.fn(), deleteMe: vi.fn() }))
vi.mock('@/shared/api/auth', () => ({ getMe: vi.fn().mockResolvedValue(null), logout: vi.fn() }))

let container: HTMLDivElement
let root: Root
let client: QueryClient

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } })
  client.setQueryData(queryKeys.me, { id: 8, username: 'admin', roles: ['ADMIN'] })
})

afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('ChangePasswordPage lazy strength field for admins', () => {
  it('renders the password form after the real PasswordStrength lazy import resolves', async () => {
    await act(async () => {
      root.render(
        <QueryClientProvider client={client}>
          <MemoryRouter initialEntries={['/profile/change-password']}>
            <ChangePasswordPage />
          </MemoryRouter>
        </QueryClientProvider>,
      )
    })

    await act(async () => {
      await import('@/features/auth/PasswordStrength')
    })

    expect(container.textContent).toContain('Strength:')
    expect(container.textContent).toContain('Change password')
    expect(container.querySelector('form')).not.toBeNull()
    expect(container.querySelector('input[name="newPassword"]')).not.toBeNull()
  })
})
