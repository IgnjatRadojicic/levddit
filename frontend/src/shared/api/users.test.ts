import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './errors'
import { mockSignInAs, resetMockDb } from './mock/db'
import { setMockLatency } from './mock/server'
import { banUser, changePassword, deleteMe, getPublicProfile, updateMe } from './users'

const fetchMock = vi.fn<typeof fetch>()

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json' },
  })
}

/** Any call that needs a login: a 401 here means the mock session is logged out. */
const touchProfile = () => updateMe({ firstName: 'Ana' })

async function errorOf(call: Promise<unknown>): Promise<ApiError> {
  const error = await call.then(() => undefined, (e: unknown) => e)
  expect(error).toBeInstanceOf(ApiError)
  return error as ApiError
}

beforeEach(() => {
  setMockLatency(0)
  resetMockDb()
})

afterEach(() => {
  vi.unstubAllGlobals()
  fetchMock.mockReset()
})

describe('own profile', () => {
  it('starts logged in as demo_user and 401s when logged out', async () => {
    expect((await touchProfile()).username).toBe('demo_user')
    mockSignInAs(null)
    expect((await errorOf(touchProfile())).status).toBe(401)
  })

  it('needs at least one field, and the password to change the email', async () => {
    expect((await errorOf(updateMe({}))).status).toBe(400)
    expect((await updateMe({ firstName: ' Ana ' })).firstName).toBe('Ana')
    const noPassword = await errorOf(updateMe({ email: 'new@example.com' }))
    expect([noPassword.status, noPassword.errorType]).toEqual([401, 'INVALID_CREDENTIALS'])
    expect((await updateMe({ email: 'new@example.com', currentPassword: 'password' })).email).toBe('new@example.com')
  })

  it('rejects an email someone else has with 409', async () => {
    const taken = await errorOf(updateMe({ email: 'admin@example.com', currentPassword: 'password' }))
    expect([taken.status, taken.errorType]).toEqual([409, 'EMAIL_TAKEN'])
  })
})

describe('real password and account requests', () => {
  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
  })

  it('sends the password change as JSON with the gateway CSRF token', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }))

    await changePassword({ currentPassword: 'old password', newPassword: 'a new password' })

    const [url, init] = fetchMock.mock.calls[0] ?? []
    expect([url, init?.method]).toEqual(['/api/users/me/password', 'PUT'])
    expect(JSON.parse(String(init?.body))).toEqual({ currentPassword: 'old password', newPassword: 'a new password' })
    expect(new Headers(init?.headers).get('Content-Type')).toBe('application/json')
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })

  it('sends account deletion as JSON with the gateway CSRF token', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }))

    await deleteMe({ password: 'current password' })

    const [url, init] = fetchMock.mock.calls[0] ?? []
    expect([url, init?.method]).toEqual(['/api/users/me', 'DELETE'])
    expect(JSON.parse(String(init?.body))).toEqual({ password: 'current password' })
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })

  it('preserves backend wrong-password problem details', async () => {
    fetchMock.mockResolvedValue(json(401, {
      status: 401,
      title: 'Unauthorized',
      detail: 'Invalid password',
      errorType: 'INVALID_CREDENTIALS',
    }))

    const error = await errorOf(changePassword({ currentPassword: 'wrong', newPassword: 'a new password' }))
    expect([error.status, error.errorType, error.message]).toEqual([401, 'INVALID_CREDENTIALS', 'Invalid password'])
  })
})

describe('other people', () => {
  it('shows a public profile without the email', async () => {
    const profile = await getPublicProfile('colleague_one')
    expect(profile.username).toBe('colleague_one')
    expect(profile).not.toHaveProperty('email')
  })

  it('lets only an admin ban, and a banned user is logged out', async () => {
    expect((await errorOf(banUser('colleague_one', { reason: 'Spam' }))).status).toBe(403)
    mockSignInAs('admin')
    await banUser('colleague_one', { reason: 'Spam' })
    mockSignInAs('colleague_one')
    expect((await errorOf(touchProfile())).status).toBe(401)
  })
})
