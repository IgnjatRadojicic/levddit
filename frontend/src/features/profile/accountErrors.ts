import { isApiError } from '@/shared/api/errors'

export interface AccountErrors {
  fields: Record<string, string>
  message?: string
  sessionEnded?: boolean
}

/** Bean Validation exposes method-property names for the DTO's cross-field rules. */
export function accountErrors(error: unknown, passwordField: 'currentPassword' | 'password'): AccountErrors {
  if (!isApiError(error)) return { fields: {}, message: "Couldn't reach Levddit. Check your connection and try again." }
  if (error.status === 401) {
    return error.errorType === 'INVALID_CREDENTIALS'
      ? { fields: { [passwordField]: 'Incorrect current password.' } }
      : { fields: {}, message: 'Your session has ended. Log in to continue.', sessionEnded: true }
  }
  if (error.errorType === 'ACCOUNT_DELETION_FORBIDDEN') {
    return { fields: {}, message: 'Administrator accounts cannot be deleted.' }
  }
  const fields: Record<string, string> = {}
  const aliases: Record<string, string> = {
    currentPasswordWithinBcryptLimit: 'currentPassword',
    newPasswordWithinBcryptLimit: 'newPassword',
    newPasswordDifferent: 'newPassword',
  }
  for (const { field, message } of error.errors) {
    const target = aliases[field] ?? field
    if (['currentPassword', 'newPassword', 'password'].includes(target)) fields[target] = message
  }
  if (Object.keys(fields).length) return { fields }
  return { fields: {}, message: error.status === 403
    ? 'This request could not be authorized. Refresh the page and try again.'
    : 'Something went wrong. Please try again.' }
}
