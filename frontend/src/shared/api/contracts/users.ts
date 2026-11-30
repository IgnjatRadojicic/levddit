export interface UserProfileResponse {
  id: number
  username: string
  email: string
  firstName: string
  lastName: string
}

/** Password change keeps this authorization and revokes other logins. */
export interface ChangePasswordRequest {
  currentPassword: string
  newPassword: string
}

/** Call logout after successful account deletion to end the browser session. */
export interface DeleteUserRequest {
  password: string
}
