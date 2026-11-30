import type { ReactNode } from 'react'
import { ProfileNavigation } from '@/features/profile/ProfileNavigation'
import { routes } from '@/shared/config/routes'
import { Button } from '@/shared/ui/Button'

export function AccountPageFrame({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="grid gap-card-gap" aria-labelledby="account-title">
      <ProfileNavigation />
      <div className="rounded-lg border border-line bg-bg p-card-pad">
        <h1 id="account-title" className="text-h3">{title}</h1>
        <div className="mt-4 grid gap-5">{children}</div>
      </div>
    </section>
  )
}

export function AccountSessionNotice({ loading }: { loading: boolean }) {
  if (loading) return <p role="status" aria-busy="true" className="text-small text-muted">Loading account…</p>
  return (
    <div className="rounded-lg border border-line bg-bg p-card-pad">
      <h1 className="text-h3">Log in to manage your account</h1>
      <Button href={routes.login} className="mt-4">Log in</Button>
    </div>
  )
}
