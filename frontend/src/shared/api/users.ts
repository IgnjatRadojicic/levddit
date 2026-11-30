import type {
  BanUserRequest,
  ChangePasswordRequest,
  DeleteUserRequest,
  PublicProfileResponse,
  UpdateUserRequest,
  UserProfileResponse,
} from './contracts/users'
import { ApiError } from './errors'
import { db, type UserRow } from './mock/db'
import { fileUrl, invalid, notBlank, requireAdmin, requireUser } from './mock/guards'
import { handle } from './mock/server'
import { http } from './http'

/*
  auth-service, /api/users/**. Password and account deletion calls use the real API; real profile calls
  live in profile.ts. Other operations below still use the mock, initially logged in as demo_user.
*/

function toProfile(u: UserRow): UserProfileResponse {
  return { id: u.id, username: u.username, email: u.email, firstName: u.firstName, lastName: u.lastName }
}

function requirePassword(user: UserRow, password: string | undefined): void {
  if (!password || password !== user.password) {
    throw new ApiError({ status: 401, title: 'Unauthorized', detail: 'Invalid password', errorType: 'INVALID_CREDENTIALS' })
  }
}

function userByName(username: string): UserRow {
  const user = db.users.find(u => u.username.toLowerCase() === username.toLowerCase() && !u.isDeleted)
  if (!user) throw new ApiError({ status: 404, title: 'Not Found', detail: `User not found: ${username}`, errorType: 'USER_NOT_FOUND' })
  return user
}

/** `PATCH /api/users/me`: at least one field. Changing the email needs `currentPassword`; 409 if the email is taken. */
export function updateMe(request: UpdateUserRequest): Promise<UserProfileResponse> {
  return handle(() => {
    const me = requireUser()
    const { firstName, lastName, email } = request
    if (firstName === undefined && lastName === undefined && email === undefined) {
      throw invalid('profileFieldPresent', 'Provide at least one of firstName, lastName, or email')
    }
    const first = firstName === undefined ? undefined : notBlank('firstName', firstName, 50)
    const last = lastName === undefined ? undefined : notBlank('lastName', lastName, 50)
    const mail = email === undefined ? undefined : notBlank('email', email, 254)
    if (mail !== undefined && !/^[^\s@]+@[^\s@]+$/.test(mail)) throw invalid('email', 'must be a well-formed email address')
    if (mail !== undefined && mail !== me.email) {
      requirePassword(me, request.currentPassword)
      if (db.users.some(u => u.id !== me.id && u.email.toLowerCase() === mail.toLowerCase())) {
        throw new ApiError({ status: 409, title: 'Conflict', detail: 'Email is already taken', errorType: 'EMAIL_TAKEN' })
      }
    }
    if (first !== undefined) me.firstName = first
    if (last !== undefined) me.lastName = last
    if (mail !== undefined) me.email = mail
    return toProfile(me)
  })
}

/** `PUT /api/users/me/password`: 401 INVALID_CREDENTIALS if the current password is wrong. Keeps this login and revokes other authorizations. */
export function changePassword(request: ChangePasswordRequest): Promise<void> {
  return http<void>('/api/users/me/password', {
    method: 'PUT',
    body: request,
  })
}

/** `PUT /api/users/me/avatar` (multipart). */
export function uploadAvatar(file: File): Promise<void> {
  return handle(() => {
    requireUser().avatarUrl = fileUrl(file)
  })
}

/** `DELETE /api/users/me/avatar` */
export function removeAvatar(): Promise<void> {
  return handle(() => {
    requireUser().avatarUrl = null
  })
}

/** `DELETE /api/users/me`: needs your password (401 INVALID_CREDENTIALS if wrong). Soft-deletes the account; caller must then log out. */
export function deleteMe(request: DeleteUserRequest): Promise<void> {
  return http<void>('/api/users/me', {
    method: 'DELETE',
    body: request,
  })
}

/** `GET /api/users/{username}`: anyone's public profile. 404 for an unknown or deleted account. */
export function getPublicProfile(username: string): Promise<PublicProfileResponse> {
  return handle(() => {
    const u = userByName(username)
    return { username: u.username, firstName: u.firstName, lastName: u.lastName, avatarUrl: u.avatarUrl, createdAt: u.createdAt }
  })
}

/** `POST /api/users/{username}/ban` (ADMIN): the reason is shown to them when they try to log in. */
export function banUser(username: string, request: BanUserRequest): Promise<void> {
  return handle(() => {
    requireAdmin()
    const reason = notBlank('reason', request.reason, 500)
    const user = userByName(username)
    user.isBanned = true
    user.banReason = reason
  })
}

/** `DELETE /api/users/{username}/ban` (ADMIN) */
export function unbanUser(username: string): Promise<void> {
  return handle(() => {
    requireAdmin()
    const user = userByName(username)
    user.isBanned = false
    user.banReason = null
  })
}
