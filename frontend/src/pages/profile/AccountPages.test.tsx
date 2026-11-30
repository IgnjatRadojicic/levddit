// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { MeResponse } from '@/shared/api/contracts/auth'
import { ApiError } from '@/shared/api/errors'
import { queryKeys } from '@/shared/api/queryKeys'
import { ChangePasswordPage } from './ChangePasswordPage'
import { DeleteAccountPage } from './DeleteAccountPage'

const api = vi.hoisted(() => ({
  changePassword: vi.fn(),
  deleteMe: vi.fn(),
  logout: vi.fn(),
  getMe: vi.fn(),
}))

vi.mock('@/shared/api/users', () => ({ changePassword: api.changePassword, deleteMe: api.deleteMe }))
vi.mock('@/shared/api/auth', () => ({ logout: api.logout, getMe: api.getMe }))
vi.mock('@/features/auth/PasswordStrength', () => ({ default: () => null }))

const regular: MeResponse = { id: 7, username: 'reader', roles: ['USER'] }
const admin: MeResponse = { id: 8, username: 'admin', roles: ['ADMIN'] }

let container: HTMLDivElement
let root: Root
let client: QueryClient

function render(element: React.ReactNode, user: MeResponse | null = regular, path = '/profile/change-password') {
  client.setQueryData(queryKeys.me, user)
  act(() => root.render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>{element}</MemoryRouter>
    </QueryClientProvider>,
  ))
}

function field(name: string): HTMLInputElement {
  const input = container.querySelector<HTMLInputElement>(`input[name="${name}"]`)
  if (!input) throw new Error(`Missing ${name} field`)
  return input
}

function fill(name: string, value: string) {
  const input = field(name)
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!
  act(() => {
    setter.call(input, value)
    input.dispatchEvent(new Event('input', { bubbles: true }))
  })
}

function button(label: string): HTMLButtonElement {
  const found = [...container.querySelectorAll('button')].find(item => item.textContent?.trim() === label)
  if (!found) throw new Error(`Missing button ${label}`)
  return found
}

async function submit() {
  const form = container.querySelector('form')
  if (!form) throw new Error('Missing form')
  await act(async () => {
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await new Promise(resolve => setTimeout(resolve, 0))
  })
}

function error(status: number, errorType?: string, errors: { field: string; message: string }[] = []) {
  return new ApiError({ status, errorType, errors })
}

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity }, mutations: { retry: false } } })
  api.changePassword.mockReset().mockResolvedValue(undefined)
  api.deleteMe.mockReset().mockResolvedValue(undefined)
  api.logout.mockReset().mockRejectedValue(new Error('logout failed'))
  api.getMe.mockReset().mockResolvedValue(null)
})

afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('ChangePasswordPage', () => {
  it('shows a login prompt for a signed-out visitor', () => {
    render(<ChangePasswordPage />, null)
    expect(container.textContent).toContain('Log in to manage your account')
    expect(container.querySelector('a[href="/oauth2/authorization/levddit"]')).not.toBeNull()
    expect(container.querySelector('form')).toBeNull()
  })

  it('shows owner navigation with Change password selected', () => {
    render(<ChangePasswordPage />)
    expect(container.querySelector('a[href="/profile/change-password"]')?.getAttribute('aria-current')).toBe('page')
    expect(container.querySelector('a[href="/profile/delete-account"]')?.getAttribute('aria-current')).toBeNull()
  })

  it('validates current password, minimum length, distinctness, confirmation and UTF-8 byte limits', async () => {
    render(<ChangePasswordPage />)
    await submit()
    expect(container.textContent).toContain('Enter your current password.')
    expect(container.textContent).toContain('Use at least 12 characters.')
    expect(container.textContent).toContain('Passwords must match.')
    expect(api.changePassword).not.toHaveBeenCalled()

    fill('currentPassword', 'old-password')
    fill('newPassword', 'old-password')
    fill('confirmation', 'old-password')
    await submit()
    expect(container.textContent).toContain('Choose a different password')
    expect(api.changePassword).not.toHaveBeenCalled()

    fill('newPassword', '😀'.repeat(19)) // 76 UTF-8 bytes
    fill('confirmation', '😀'.repeat(19))
    await submit()
    expect(container.textContent).toContain('Use at most 72 UTF-8 bytes.')
    expect(api.changePassword).not.toHaveBeenCalled()
  })

  it('sends passwords without trimming, clears them on success and leaves the current session cached', async () => {
    render(<ChangePasswordPage />)
    fill('currentPassword', ' old password ')
    fill('newPassword', '  new password  ')
    fill('confirmation', '  new password  ')
    await submit()
    expect(api.changePassword).toHaveBeenCalledWith({ currentPassword: ' old password ', newPassword: '  new password  ' })
    expect(container.textContent).toContain('Your password has been changed.')
    expect(field('currentPassword').value).toBe('')
    expect(field('newPassword').value).toBe('')
    expect(field('confirmation').value).toBe('')
    expect(client.getQueryData(queryKeys.me)).toEqual(regular)
  })

  it('shows a wrong-password field error without treating it as an ended session', async () => {
    api.changePassword.mockRejectedValueOnce(error(401, 'INVALID_CREDENTIALS'))
    render(<ChangePasswordPage />)
    fill('currentPassword', 'wrong')
    fill('newPassword', 'new-password-12')
    fill('confirmation', 'new-password-12')
    await submit()
    expect(container.textContent).toContain('Incorrect current password.')
    expect(container.querySelector('form')).not.toBeNull()
    expect(client.getQueryData(queryKeys.me)).toEqual(regular)
  })

  it('maps backend password rule aliases to their visible fields', async () => {
    api.changePassword.mockRejectedValueOnce(error(400, undefined, [
      { field: 'newPasswordDifferent', message: 'New password must differ from the current password' },
    ]))
    render(<ChangePasswordPage />)
    fill('currentPassword', 'old-password')
    fill('newPassword', 'new-password-12')
    fill('confirmation', 'new-password-12')
    await submit()
    expect(field('newPassword').getAttribute('aria-invalid')).toBe('true')
    expect(container.textContent).toContain('New password must differ from the current password')
  })

  it('shows a login prompt for a 401 that means the session ended', async () => {
    api.changePassword.mockRejectedValueOnce(error(401))
    render(<ChangePasswordPage />)
    fill('currentPassword', 'old-password')
    fill('newPassword', 'new-password-12')
    fill('confirmation', 'new-password-12')
    await submit()
    expect(container.textContent).toContain('Your session has ended')
    expect(container.querySelector('form')).toBeNull()
    expect(container.querySelector('a[href="/oauth2/authorization/levddit"]')).not.toBeNull()
  })

  it('does not submit a second change while the first request is pending', async () => {
    let resolve!: () => void
    api.changePassword.mockReturnValueOnce(new Promise<void>(done => { resolve = done }))
    render(<ChangePasswordPage />)
    fill('currentPassword', 'old-password')
    fill('newPassword', 'new-password-12')
    fill('confirmation', 'new-password-12')
    const form = container.querySelector('form')!
    await act(async () => {
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
      await Promise.resolve()
      form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
      await Promise.resolve()
    })
    expect(api.changePassword).toHaveBeenCalledTimes(1)
    await act(async () => { resolve(); await new Promise(done => setTimeout(done, 0)) })
  })
})

describe('DeleteAccountPage', () => {
  it('follows the OIDC logout redirect after deleting the account', async () => {
    const assign = vi.fn()
    api.logout.mockResolvedValueOnce({ redirectUrl: '/connect/logout?id_token_hint=test' })
    render(<DeleteAccountPage />, regular, '/profile/delete-account')
    fill('password', 'password')
    vi.stubGlobal('window', {
      location: { assign },
      addEventListener: window.addEventListener.bind(window),
      removeEventListener: window.removeEventListener.bind(window),
    })
    await submit()
    expect(assign).toHaveBeenCalledWith('/connect/logout?id_token_hint=test')
    expect(api.deleteMe).toHaveBeenCalledTimes(1)
    expect(client.getQueryData(queryKeys.me)).toBeNull()
  })

  it('refreshes the session check when a deletion request reports session expiry', async () => {
    api.deleteMe.mockRejectedValueOnce(error(401))
    const invalidate = vi.spyOn(client, 'invalidateQueries')
    render(<DeleteAccountPage />, regular, '/profile/delete-account')
    fill('password', 'password')
    await submit()
    expect(invalidate).toHaveBeenCalledWith({ queryKey: queryKeys.me })
    expect(container.querySelector('form')).toBeNull()
    expect(api.logout).not.toHaveBeenCalled()
  })

  it('does not show the deletion form to an administrator', () => {
    render(<DeleteAccountPage />, admin, '/profile/delete-account')
    expect(container.textContent).toContain('Administrator accounts cannot be deleted.')
    expect(container.querySelector('form')).toBeNull()
    expect(container.querySelector('a[href="/profile/delete-account"]')?.getAttribute('aria-current')).toBe('page')
  })

  it('does not submit without a password or for a signed-out visitor', async () => {
    render(<DeleteAccountPage />, regular, '/profile/delete-account')
    await submit()
    expect(container.textContent).toContain('Enter your current password to confirm deletion.')
    expect(api.deleteMe).not.toHaveBeenCalled()
    render(<DeleteAccountPage />, null, '/profile/delete-account')
    expect(container.textContent).toContain('Log in to manage your account')
    expect(container.querySelector('form')).toBeNull()
  })

  it('shows incorrect credentials on the password field and keeps the deletion form open', async () => {
    api.deleteMe.mockRejectedValueOnce(error(401, 'INVALID_CREDENTIALS'))
    render(<DeleteAccountPage />, regular, '/profile/delete-account')
    fill('password', 'wrong')
    await submit()
    expect(container.textContent).toContain('Incorrect current password.')
    expect(container.querySelector('form')).not.toBeNull()
    expect(api.logout).not.toHaveBeenCalled()
  })

  it('clears private cached data after deletion and retries only logout when that step fails', async () => {
    const publicKey = queryKeys.profile.public('reader')
    const privateKey = queryKeys.posts.byAuthor(7, 5)
    client.setQueryData(publicKey, { username: 'reader' })
    client.setQueryData(privateKey, [{ id: 3 }])
    render(<DeleteAccountPage />, regular, '/profile/delete-account')
    fill('password', ' password ')
    await submit()
    expect(api.deleteMe).toHaveBeenCalledWith({ password: ' password ' })
    expect(api.logout).toHaveBeenCalledTimes(1)
    expect(container.textContent).toContain('Account deleted')
    expect(container.textContent).toContain("couldn't finish logging out")
    expect(client.getQueryData(queryKeys.me)).toBeNull()
    expect(client.getQueryData(publicKey)).toBeUndefined()
    expect(client.getQueryData(privateKey)).toBeUndefined()

    api.logout.mockRejectedValueOnce(new Error('still offline')).mockResolvedValueOnce({ redirectUrl: '/' })
    await act(async () => { button('Retry logout').click(); await new Promise(resolve => setTimeout(resolve, 0)) })
    expect(api.logout).toHaveBeenCalledTimes(2)
    expect(api.deleteMe).toHaveBeenCalledTimes(1)
  })

  it('does not send duplicate deletion requests while one is pending', async () => {
    let resolve!: () => void
    api.deleteMe.mockReturnValueOnce(new Promise<void>(done => { resolve = done }))
    render(<DeleteAccountPage />, regular, '/profile/delete-account')
    fill('password', 'password')
    const form = container.querySelector('form')!
    act(() => form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })))
    act(() => form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })))
    expect(api.deleteMe).toHaveBeenCalledTimes(1)
    await act(async () => { resolve(); await new Promise(done => setTimeout(done, 0)) })
  })
})
