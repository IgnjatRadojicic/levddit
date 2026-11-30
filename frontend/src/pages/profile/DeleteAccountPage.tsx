import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { PasswordField } from '@/features/auth/PasswordField'
import { accountErrors, type AccountErrors } from '@/features/profile/accountErrors'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { logout } from '@/shared/api/auth'
import { deleteMe } from '@/shared/api/users'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { Button } from '@/shared/ui/Button'
import { Notice } from '@/shared/ui/Notice'
import { AccountPageFrame, AccountSessionNotice } from './AccountPageFrame'

export function DeleteAccountPage() {
  const { user, loading } = useCurrentUser()
  const queryClient = useQueryClient()
  const [password, setPassword] = useState('')
  const [errors, setErrors] = useState<AccountErrors>({ fields: {} })
  const [busy, setBusy] = useState(false)
  const [deleted, setDeleted] = useState(false)
  const [logoutFailed, setLogoutFailed] = useState(false)
  const locked = useRef(false)
  const passwordRef = useRef<HTMLInputElement>(null)

  useEffect(() => {
    if (errors.fields.password) passwordRef.current?.focus()
  }, [errors])

  async function finishLogout() {
    setBusy(true)
    setLogoutFailed(false)
    try {
      const { redirectUrl } = await logout()
      window.location.assign(redirectUrl)
    } catch {
      // Deletion has already succeeded. Only logout may be retried from this point.
      setLogoutFailed(true)
    } finally {
      locked.current = false
      setBusy(false)
    }
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (locked.current || deleted || user?.roles.includes('ADMIN')) return
    if (!password.trim()) {
      setErrors({ fields: { password: 'Enter your current password to confirm deletion.' } })
      return
    }
    locked.current = true
    setBusy(true)
    setErrors({ fields: {} })
    try {
      await deleteMe({ password })
    } catch (error) {
      const nextErrors = accountErrors(error, 'password')
      setErrors(nextErrors)
      if (nextErrors.sessionEnded) void queryClient.invalidateQueries({ queryKey: queryKeys.me })
      locked.current = false
      setBusy(false)
      return
    }
    setPassword('')
    setDeleted(true)
    // Cancel outstanding requests before removing profile, public profile, posts and membership data.
    await queryClient.cancelQueries()
    queryClient.removeQueries({ predicate: query => query.queryKey[0] !== queryKeys.me[0] })
    queryClient.setQueryData(queryKeys.me, null)
    await finishLogout()
  }

  if (deleted) return (
    <AccountPageFrame title="Account deleted">
      <Notice tone="info">Your account has been deleted.</Notice>
      {logoutFailed ? (
        <>
          <Notice tone="error">Your account was deleted, but we couldn't finish logging out. Try logging out again.</Notice>
          <Button disabled={busy} onClick={() => {
            if (locked.current) return
            locked.current = true
            void finishLogout()
          }}>{busy ? 'Logging out…' : 'Retry logout'}</Button>
        </>
      ) : <p role="status" className="text-small text-muted">Logging out…</p>}
    </AccountPageFrame>
  )
  if (loading || !user) return <AccountSessionNotice loading={loading} />
  return (
    <AccountPageFrame title="Delete account">
      {user.roles.includes('ADMIN') ? <Notice tone="info">Administrator accounts cannot be deleted.</Notice> : (
        <>
          <p className="text-small text-muted">Your account and public profile will become unavailable, and you will be logged out. There is no option to restore your account in the app.</p>
          <p className="text-small text-muted">Your posts and comments will remain. Deletion does not erase your stored personal data, and your username and email will remain reserved.</p>
          {errors.message && <Notice tone="error">{errors.message}</Notice>}
          {errors.sessionEnded ? <Button href={routes.login}>Log in</Button> : (
            <form onSubmit={event => void submit(event)} noValidate aria-busy={busy}>
              <fieldset disabled={busy} className="grid min-w-0 gap-5">
                <PasswordField ref={passwordRef} label="Current password" name="password" value={password} onChange={setPassword} autoComplete="current-password" error={errors.fields.password} />
                <div className="flex flex-col gap-3 sm:flex-row">
                  <Button type="submit" variant="danger" disabled={busy}>{busy ? 'Deleting account…' : 'Delete my account'}</Button>
                  {!busy && <Button href={routes.profile} variant="secondary">Cancel</Button>}
                </div>
              </fieldset>
            </form>
          )}
        </>
      )}
    </AccountPageFrame>
  )
}
