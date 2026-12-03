import { useState, type ReactNode } from 'react'
import { NavLink } from 'react-router'
import { useMyCommunities } from '@/features/communities/hooks'
import { CommunityAvatar } from '@/features/communities/CommunityAvatar'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { Compass, Home, ChevronLeft, ChevronRight, ChevronDown, X, ShieldCheck, Layers } from 'lucide-react'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'

const MY_COMMUNITIES_LIMIT = 10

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
      reloadDocument={to === routes.admin}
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

function CommunitySkeleton() {
  return (
    <div aria-busy="true" aria-label="Loading your communities" className="grid gap-2 px-3">
      {[0, 1, 2].map(i => (
        <span key={i} className="h-4 animate-pulse rounded-sm bg-surface" />
      ))}
    </div>
  )
}

/** The forum's sidebar navigation. */
export function Sidebar({ id, variant, onToggle }: SidebarProps) {
  const [communitiesOpen, setCommunitiesOpen] = useState(true)
  const { user } = useCurrentUser()
  const rail = variant === 'rail'
  // The section is hidden in the rail, so don't fetch it there either.
  const mine = useMyCommunities({ page: 0, size: MY_COMMUNITIES_LIMIT }, !rail && user !== undefined && user !== null)
  const joined = mine.data?.content ?? []
  const communitiesId = `${id}-communities`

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

        {!rail && (
          <section aria-label="Your communities" className="mt-5 px-3">
            <h2 className="px-1">
              <button
                type="button"
                onClick={() => setCommunitiesOpen(open => !open)}
                aria-expanded={communitiesOpen}
                aria-controls={communitiesId}
                className="flex w-full cursor-pointer items-center justify-between gap-2 rounded-sm px-2 py-1 text-left text-label font-semibold uppercase tracking-wide text-muted hover:bg-surface hover:text-ink focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
              >
                <span>Your communities</span>
                <ChevronDown
                  className={cn(
                    'size-4 flex-none transition-transform duration-240 ease-in-out motion-reduce:transition-none',
                    !communitiesOpen && '-rotate-90',
                  )}
                  aria-hidden="true"
                />
              </button>
            </h2>
            <div
              id={communitiesId}
              inert={!communitiesOpen}
              aria-hidden={!communitiesOpen}
              className={cn(
                'grid transition-[grid-template-rows,opacity] duration-240 ease-in-out motion-reduce:transition-none',
                communitiesOpen ? 'grid-rows-[1fr] opacity-100' : 'grid-rows-[0fr] opacity-0',
              )}
            >
              <div className="min-h-0 overflow-hidden pt-0.5">
                {user === null ? (
                  <div className="rounded-sm bg-surface px-3 py-2.5">
                    <p className="text-label text-muted">Log in to see your communities.</p>
                    <a href={routes.login} className="mt-1 inline-block text-small font-medium text-accent underline underline-offset-4 hover:no-underline">
                      Log in
                    </a>
                  </div>
                ) : user === undefined ? (
                  <CommunitySkeleton />
                ) : mine.isPending ? (
                  <CommunitySkeleton />
                ) : mine.error ? (
                  <div className="px-3 text-label text-muted">
                    <p>Couldn't load your communities.</p>
                    <button type="button" onClick={() => void mine.refetch()} className="cursor-pointer font-medium text-accent underline underline-offset-4">
                      Try again
                    </button>
                  </div>
                ) : joined.length === 0 ? (
                  <p className="px-3 text-label text-muted">
                    You haven't joined any communities yet.{' '}
                    <NavLink to={routes.communities} className="font-medium text-accent underline underline-offset-4 hover:no-underline">
                      Discover communities
                    </NavLink>
                  </p>
                ) : (
                  <ul className="flex flex-col gap-0.5">
                    {joined.map(community => (
                      <li key={community.name}>
                        <SidebarLink
                          to={routes.community(community.name)}
                          rail={false}
                          label={`l/${community.name}`}
                          icon={<CommunityAvatar name={community.name} size="sm" />}
                        />
                      </li>
                    ))}
                  </ul>
                )}
                {(mine.data?.totalElements ?? 0) > MY_COMMUNITIES_LIMIT && (
                  <div className="pt-1">
                    <SidebarLink
                      to={routes.communitiesJoined}
                      rail={false}
                      label="See all communities"
                      icon={<Layers className="size-5 flex-none" aria-hidden="true" />}
                    />
                  </div>
                )}
              </div>
            </div>
          </section>
        )}
      </nav>
    </div>
  )
}
