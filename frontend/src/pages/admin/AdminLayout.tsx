import { useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { http } from '@/shared/api/http'
import { isApiError } from '@/shared/api/errors'
import { ShieldCheck } from 'lucide-react'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { routes } from '@/shared/config/routes'
import { Button } from '@/shared/ui/Button'
import { Notice } from '@/shared/ui/Notice'

/** Keep short-lived CDN access current, including after a laptop sleeps. */
function useAdminAccess(enabled: boolean) {
  const [denied, setDenied] = useState(false)
  useEffect(() => {
    if (!enabled) return
    let stopped = false
    let pending = false
    let timer: ReturnType<typeof setTimeout> | undefined
    const schedule = (delay: number) => {
      if (timer) clearTimeout(timer)
      timer = setTimeout(renew, delay)
    }
    async function renew() {
      if (stopped || pending) return
      pending = true
      try {
        const result = await http<{ expiresAt: number }>('/admin/access', { method: 'POST' })
        if (!stopped) {
          setDenied(false)
          schedule(Number.isFinite(result?.expiresAt) ? Math.max(10000, result.expiresAt - Date.now() - 60000) : 30000)
        }
      } catch (error) {
        if (!stopped) {
          if (isApiError(error) && [401, 403, 404].includes(error.status)) setDenied(true)
          else schedule(30000)
        }
      } finally { pending = false }
    }
    const resume = () => { if (document.visibilityState === 'visible') void renew() }
    void renew()
    window.addEventListener('focus', resume)
    document.addEventListener('visibilitychange', resume)
    return () => {
      stopped = true
      if (timer) clearTimeout(timer)
      window.removeEventListener('focus', resume)
      document.removeEventListener('visibilitychange', resume)
    }
  }, [enabled])
  return denied
}

/** Child pages never mount, or issue requests, before the session is confirmed as ADMIN. */
export function AdminLayout() {
  const { user, loading } = useCurrentUser()
  const location = useLocation()
  const denied = useAdminAccess(!loading && !!user?.roles.includes('ADMIN'))
  const child = location.pathname.replace(/^\/admin-app/, '').replace(/^\/index\.html$/, '')
  const recovery = `/admin${['', '/', '/users', '/communities', '/posts'].includes(child) ? child : ''}${location.search}`
  if (loading) return <Notice tone="info">Checking administrator access…</Notice>
  if (!user?.roles.includes('ADMIN')) return (
    <section className="grid gap-4 rounded-lg border border-line bg-bg p-card-pad">
      <ShieldCheck className="size-5 text-accent" aria-hidden="true" />
      <h1 className="text-h2">Admins only</h1>
      <p className="text-small text-muted">You need an administrator account to view this area.</p>
      <div><Button href={user ? routes.home : routes.login}>{user ? 'Go to home' : 'Log in'}</Button></div>
    </section>
  )
  if (denied) return (
    <section className="grid gap-4 rounded-lg border border-line bg-bg p-card-pad">
      <h1 className="text-h2">Administrator access ended</h1>
      <p className="text-small text-muted">Your session may have expired. Reopen the admin area to continue.</p>
      <div><Button href={recovery}>Reopen admin area</Button></div>
    </section>
  )
  return <div className="grid gap-5">
    <nav aria-label="Administration" className="flex flex-wrap gap-1 rounded-lg border border-line bg-bg p-2">
      {([[routes.adminApp, 'Overview'], [routes.adminCommunities, 'Communities'], [routes.adminUsers, 'Users'], [routes.adminPosts, 'Posts']] as const).map(([to, label]) => (
        <NavLink key={to} to={to} end className="rounded-btn px-4 py-2 text-small font-medium text-muted hover:bg-surface hover:text-ink aria-[current=page]:bg-surface aria-[current=page]:text-accent">{label}</NavLink>
      ))}
    </nav>
    <Outlet />
  </div>
}
