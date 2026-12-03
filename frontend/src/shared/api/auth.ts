import type { CsrfResponse, LoginRequest, MeResponse, RedirectResponse, RegisterRequest, VerifyEmailRequest, VerifyEmailResponse } from './contracts/auth'
import { isApiError } from './errors'
import { http } from './http'

/*
  The login session. Real requests only: the auth flow never had a mock. "Log in" itself is a page load,
  not a call: `routes.login` (the gateway's OAuth start), which brings the browser to the sign-in page.
*/

/** `GET /api/me`: who is logged in, or null when nobody is. */
export async function getMe(): Promise<MeResponse | null> {
  return (await http<MeResponse | undefined>('/api/me')) ?? null
}

/**
 * `POST /logout`: ends the gateway's session and answers where to go next. The caller must follow
 * `redirectUrl`: it ends auth-service's own login too, or the next "Log in" would skip the password.
 */
export function logout(): Promise<RedirectResponse> {
  return http<RedirectResponse>('/logout', { method: 'POST' })
}

/** `GET /api/auth/csrf`: auth-service's token for login, register and email verification (it also starts its session). */
export function getCsrf(): Promise<CsrfResponse> {
  return http<CsrfResponse>('/api/auth/csrf')
}

/**
 * Runs a login, register or verification write with a fresh auth-service token. A plain 403 means the token was
 * missing or stale (its session expired): get a new one and try once more. A banned account's 403 is a real answer.
 */
async function withAuthCsrf<T>(send: (csrf: CsrfResponse) => Promise<T>): Promise<T> {
  try {
    return await send(await getCsrf())
  } catch (error) {
    if (!isApiError(error) || error.status !== 403 || error.errorType === 'USER_BANNED') throw error
    return send(await getCsrf())
  }
}

/**
 * `POST /api/auth/login`: answers where to go next (follow it with a page load; it finishes the OAuth login).
 * 401 `INVALID_CREDENTIALS` for a wrong password and an unknown email alike; 403 `USER_BANNED` with
 * `banReason`; 429 `RATE_LIMITED` with `retryAfter`.
 */
export function login({ email, password }: LoginRequest): Promise<RedirectResponse> {
  return withAuthCsrf(csrf =>
    http<RedirectResponse>('/api/auth/login', {
      method: 'POST',
      body: new URLSearchParams({ email, password }),
      headers: { [csrf.headerName]: csrf.token },
      xsrf: false,
    }),
  )
}

/**
 * `POST /api/auth/register`: keeps the sign-up and emails a code (202, no body). The account exists only once
 * `verifyEmail` succeeds in this same browser (auth-service's session remembers the sign-up). Errors: see
 * `RegisterRequest`.
 */
export function register(request: RegisterRequest): Promise<void> {
  return withAuthCsrf(csrf =>
    http<void>('/api/auth/register', {
      method: 'POST',
      body: request,
      headers: { [csrf.headerName]: csrf.token },
      xsrf: false,
    }),
  )
}

/** Attempts email verification; an unknown email, invalid or expired code all answer `{ verified: false }`. */
export function verifyEmail(request: VerifyEmailRequest): Promise<VerifyEmailResponse> {
  return withAuthCsrf(csrf =>
    http<VerifyEmailResponse>('/api/auth/verify-email', {
      method: 'POST',
      body: request,
      headers: { [csrf.headerName]: csrf.token },
      xsrf: false,
    }),
  )
}

/** Requests another code. The backend always answers accepted to avoid disclosing whether an email is registered. */
export function resendVerification(email: string): Promise<void> {
  return withAuthCsrf(csrf =>
    http<void>('/api/auth/resend-verification', {
      method: 'POST',
      body: { email },
      headers: { [csrf.headerName]: csrf.token },
      xsrf: false,
    }),
  )
}
