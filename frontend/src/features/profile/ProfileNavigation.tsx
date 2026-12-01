import { NavLink } from 'react-router'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'

/** Only the owner's profile uses this navigation; public profiles have no account controls. */
export function ProfileNavigation() {
  return (
    <nav aria-label="Profile sections" className="flex flex-wrap gap-1">
      {([
        [routes.profile, 'Overview'],
        [routes.notificationPreferences, 'Notifications'],
        [routes.changePassword, 'Change password'],
        [routes.deleteAccount, 'Delete account'],
      ] as const).map(([to, label]) => (
        <NavLink key={to} to={to} end className={({ isActive }) => cn(
          'inline-flex min-h-btn items-center rounded-btn px-4 py-2 text-small font-semibold hover:bg-surface',
          isActive ? 'bg-surface text-ink' : 'text-muted',
        )}>{label}</NavLink>
      ))}
    </nav>
  )
}
