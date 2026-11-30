import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './errors'
import { changePassword, deleteMe } from './users'

const fetchMock = vi.fn<typeof fetch>()
function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/problem+json' } })
}
async function errorOf(call: Promise<unknown>): Promise<ApiError> {
  const error = await call.then(() => undefined, (e: unknown) => e)
  expect(error).toBeInstanceOf(ApiError)
  return error as ApiError
}
afterEach(() => { vi.unstubAllGlobals(); fetchMock.mockReset() })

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
