import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { useMutation } from '@tanstack/react-query'
import { PasswordField, PasswordRules } from '@/features/auth/PasswordField'
import { checkPassword, utf8Bytes } from '@/features/auth/password'
import { accountErrors, type AccountErrors } from '@/features/profile/accountErrors'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { changePassword } from '@/shared/api/users'
import { routes } from '@/shared/config/routes'
import { Button } from '@/shared/ui/Button'
import { Notice } from '@/shared/ui/Notice'
import { AccountPageFrame, AccountSessionNotice } from './AccountPageFrame'

export function ChangePasswordPage() {
  const { user, loading } = useCurrentUser()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const [errors, setErrors] = useState<AccountErrors>({ fields: {} })
  const [saved, setSaved] = useState(false)
  const locked = useRef(false)
  const formRef = useRef<HTMLFormElement>(null)
  const rulesId = useId()

  useEffect(() => {
    const field = Object.keys(errors.fields)[0]
    if (field) formRef.current?.querySelector<HTMLInputElement>(`[name="${field}"]`)?.focus()
  }, [errors])

  const save = useMutation({
    // Passwords stay in local form state, never in mutation variables or a query cache.
    mutationFn: () => changePassword({ currentPassword: current, newPassword: next }),
    onSuccess: () => {
      setCurrent('')
      setNext('')
      setConfirmation('')
      setSaved(true)
    },
    onError: error => setErrors(accountErrors(error, 'currentPassword')),
    onSettled: () => { locked.current = false },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (locked.current) return
    setSaved(false)
    const fields: Record<string, string> = {}
    if (!current.trim()) fields.currentPassword = 'Enter your current password.'
    else if (utf8Bytes(current) > 72) fields.currentPassword = 'Use at most 72 UTF-8 bytes.'
    const check = checkPassword(next)
    if (!next.trim() || !check.longEnough) fields.newPassword = 'Use at least 12 characters.'
    else if (!check.fitsLimit) fields.newPassword = 'Use at most 72 UTF-8 bytes.'
    else if (next === current) fields.newPassword = 'Choose a different password from your current one.'
    if (!confirmation || confirmation !== next) fields.confirmation = 'Passwords must match.'
    setErrors({ fields })
    if (Object.keys(fields).length) return
    locked.current = true
    save.mutate()
  }

  if (loading || !user) return <AccountSessionNotice loading={loading} />
  return (
    <AccountPageFrame title="Change password">
      <p className="text-small text-muted">Update your password. You will stay logged in on this device. Your other sessions will be signed out within 15 minutes.</p>
      {saved && <Notice tone="info">Your password has been changed.</Notice>}
      {errors.message && <Notice tone="error">{errors.message}</Notice>}
      {errors.sessionEnded ? <Button href={routes.login}>Log in</Button> : (
        <form ref={formRef} onSubmit={submit} noValidate aria-busy={save.isPending}>
          <fieldset disabled={save.isPending} className="grid min-w-0 gap-5">
            <PasswordField label="Current password" name="currentPassword" value={current} onChange={setCurrent} autoComplete="current-password" error={errors.fields.currentPassword} />
            <PasswordField label="New password" name="newPassword" value={next} onChange={setNext} autoComplete="new-password" error={errors.fields.newPassword} rulesId={rulesId} userInputs={[user.username]} />
            <PasswordField label="Confirm new password" name="confirmation" value={confirmation} onChange={setConfirmation} autoComplete="new-password" showStrength={false} error={errors.fields.confirmation} />
            <PasswordRules id={rulesId} password={next} />
            <div className="flex flex-col gap-3 sm:flex-row">
              <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Saving…' : 'Change password'}</Button>
              {!save.isPending && <Button href={routes.profile} variant="secondary">Cancel</Button>}
            </div>
          </fieldset>
        </form>
      )}
    </AccountPageFrame>
  )
}
