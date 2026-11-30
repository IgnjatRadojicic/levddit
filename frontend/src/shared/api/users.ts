import type { ChangePasswordRequest, DeleteUserRequest } from './contracts/users'
import { http } from './http'

/** `PUT /api/users/me/password`: 401 INVALID_CREDENTIALS if the current password is wrong. Keeps this login and revokes other authorizations. */
export function changePassword(request: ChangePasswordRequest): Promise<void> {
  return http<void>('/api/users/me/password', {
    method: 'PUT',
    body: request,
  })
}

/** `DELETE /api/users/me`: needs your password (401 INVALID_CREDENTIALS if wrong). Soft-deletes the account; caller must then log out. */
export function deleteMe(request: DeleteUserRequest): Promise<void> {
  return http<void>('/api/users/me', {
    method: 'DELETE',
    body: request,
  })
}
