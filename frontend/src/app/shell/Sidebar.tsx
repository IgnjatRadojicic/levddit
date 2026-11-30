import { type ReactNode } from 'react'
import { NavLink } from 'react-router'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { Compass, Home, ChevronLeft, ChevronRight, X, ShieldCheck } from 'lucide-react'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'

export interface SidebarProps {
  id: string
  /** Desktop: open beside the page, or collapsed to a rail of icons. */
  variant: 'open' | 'rail' | 'drawer'
  /** Desktop: collapse or expand. Drawer: close. */
  onToggle: () => void
}

/** One row: an icon and a label. In the rail only the icon shows, and the label stays for screen readers. */
function SidebarLink({ to, icon, label, rail, end }: { to: string; icon: ReactNode; label: string; rail: boolean; end?: boolean }) {
  return (
    <NavLink
      to={to}
      end={end}
      title={rail ? label : undefined}
      className={cn(
        'transition-[padding,gap] duration-240 ease-in-out motion-reduce:transition-none flex min-h-10 items-center gap-3 rounded-sm px-3 text-small font-medium text-muted hover:bg-surface hover:text-ink',
        'aria-[current=page]:bg-surface aria-[current=page]:text-ink',
        rail && 'gap-0 px-[10px]',
      )}
    >
      {icon}
      <span className={cn('truncate transition-[max-width,opacity] duration-240 ease-in-out motion-reduce:transition-none', rail ? 'max-w-0 opacity-0' : 'max-w-sidebar opacity-100')}>{label}</span>
    </NavLink>
  )
}

/** The forum's sidebar navigation. */
export function Sidebar({ id, variant, onToggle }: SidebarProps) {
  const { user } = useCurrentUser()
  const rail = variant === 'rail'

  return (
    <div className="relative h-full">
      <button
        type="button"
        className={cn(
          'absolute z-10 grid cursor-pointer place-items-center text-muted hover:bg-surface hover:text-ink focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent',
          variant === 'drawer'
            ? 'top-3 right-3 size-10 rounded-btn'
            : 'top-3 left-full -ml-px h-10 w-7 rounded-r-md border border-line bg-bg shadow-sm',
        )}
        aria-label={variant === 'drawer' ? 'Close menu' : rail ? 'Expand sidebar' : 'Collapse sidebar'}
        title={variant === 'drawer' ? 'Close menu' : rail ? 'Expand sidebar' : 'Collapse sidebar'}
        aria-expanded={variant === 'drawer' ? true : !rail}
        aria-controls={variant === 'drawer' ? undefined : id}
        onClick={onToggle}
      >
        {variant === 'drawer' ? <X className="size-5" aria-hidden="true" />
          : rail ? <ChevronRight className="size-4" aria-hidden="true" />
          : <ChevronLeft className="size-4" aria-hidden="true" />}
      </button>
      <nav id={id} aria-label="Forum" className={cn('flex h-full flex-col overflow-y-auto', variant === 'drawer' ? 'pt-16' : 'pt-3')}>
        <div className="flex flex-col gap-0.5 px-3 pt-1">
          <SidebarLink to={routes.home} end rail={rail} label="Home" icon={<Home className="size-5 flex-none" aria-hidden="true" />} />
          <SidebarLink to={routes.communities} rail={rail} label="Discover" icon={<Compass className="size-5 flex-none" aria-hidden="true" />} />
          {user?.roles.includes('ADMIN') && <SidebarLink to={routes.admin} rail={rail} label="Admin dashboard" icon={<ShieldCheck className="size-5 flex-none" aria-hidden="true" />} />}
        </div>

      </nav>
    </div>
  )
}
