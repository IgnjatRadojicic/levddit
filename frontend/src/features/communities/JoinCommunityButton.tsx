import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Loader2, Minus, Plus, UserMinus, UserPlus } from 'lucide-react'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { joinCommunity, leaveCommunity } from '@/shared/api/communities'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'
import { useCommunityMembership } from './hooks'

const actionButton = 'flex flex-none cursor-pointer items-center gap-1.5 rounded-btn border border-line px-3 py-2 text-small font-medium text-ink hover:bg-surface disabled:cursor-wait disabled:opacity-60'

export interface JoinCommunityButtonProps {
  name: string
  className?: string
}

/**
 * A list row's Join/Leave. `joined` comes with the row from the server (list and joined-list responses
 * carry it), so no per-row membership lookup is needed. A visitor without a session gets the login link.
 */
export function JoinCommunityButton({ name, joined, className }: JoinCommunityButtonProps & { joined: boolean }) {
  const { user } = useCurrentUser()
  const client = useQueryClient()

  // Awaited, so the button stays pending until the row's `joined` and member count come back from the
  // server; otherwise it would flash the old state between the click and the refetch.
  async function refresh() {
    void client.invalidateQueries({ queryKey: queryKeys.communities.detail(name) })
    if (user) void client.invalidateQueries({ queryKey: queryKeys.communities.membership(name, user.id) })
    void client.invalidateQueries({ queryKey: queryKeys.posts.followingPages })
    await Promise.all([
      client.invalidateQueries({ queryKey: queryKeys.communities.lists }),
      client.invalidateQueries({ queryKey: queryKeys.communities.mine }),
    ])
  }

  const join = useMutation({ mutationFn: () => joinCommunity(name), onSuccess: refresh })
  const leave = useMutation({ mutationFn: () => leaveCommunity(name), onSuccess: refresh })

  if (user === null) {
    return (
      <a href={routes.login} aria-label={`Log in to join l/${name}`} className={cn(actionButton, className)}>
        <Plus className="size-4" aria-hidden="true" /> Join
      </a>
    )
  }

  const pending = user === undefined || join.isPending || leave.isPending
  const failed = join.isError || leave.isError

  return (
    <button
      type="button"
      disabled={pending}
      onClick={() => (joined ? leave.mutate() : join.mutate())}
      className={cn(actionButton, failed && 'border-accent text-accent', className)}
    >
      {join.isPending || leave.isPending ? (
        <Loader2 className="size-4 animate-spin" aria-hidden="true" />
      ) : joined ? (
        <Minus className="size-4" aria-hidden="true" />
      ) : (
        <Plus className="size-4" aria-hidden="true" />
      )}
      {join.isPending ? 'Joining…' : leave.isPending ? 'Leaving…' : joined ? (leave.isError ? 'Retry leave' : 'Leave') : join.isError ? 'Retry join' : 'Join'}
    </button>
  )
}

/**
 * The community page's Join/Leave. The membership query lives in the logged-in child only: a visitor
 * without a session renders the login link and never calls /members/me.
 */
export function CommunityMembershipButton({ name, className }: JoinCommunityButtonProps) {
  const { user } = useCurrentUser()

  if (user === null) {
    return (
      <a href={routes.login} aria-label="Log in to join" className={cn(actionButton, className)}>
        <UserPlus className="size-4" aria-hidden="true" /> Join
      </a>
    )
  }

  if (user === undefined) {
    return (
      <button type="button" disabled className={cn(actionButton, className)}>
        <UserPlus className="size-4" aria-hidden="true" /> Join
      </button>
    )
  }

  return <LoggedInMembershipButton name={name} userId={user.id} className={className} />
}

function LoggedInMembershipButton({ name, userId, className }: JoinCommunityButtonProps & { userId: number }) {
  const client = useQueryClient()
  const membership = useCommunityMembership(name, userId)

  function invalidate() {
    void client.invalidateQueries({ queryKey: queryKeys.communities.membership(name, userId) })
    void client.invalidateQueries({ queryKey: queryKeys.communities.detail(name) })
    void client.invalidateQueries({ queryKey: queryKeys.communities.list({}) })
    void client.invalidateQueries({ queryKey: queryKeys.communities.mine })
    void client.invalidateQueries({ queryKey: queryKeys.posts.followingPages })
  }

  const join = useMutation({ mutationFn: () => joinCommunity(name), onSuccess: invalidate })
  const leave = useMutation({ mutationFn: () => leaveCommunity(name), onSuccess: invalidate })

  const joined = membership.data?.joined ?? false
  const pending = membership.isPending || join.isPending || leave.isPending
  const error = membership.isError
    ? `Couldn't check your membership in l/${name}.`
    : join.isError
      ? `Couldn't join l/${name}. Try again.`
      : leave.isError
        ? `Couldn't leave l/${name}. Try again.`
        : null

  return (
    <div className={cn('flex flex-col items-end gap-1', className)}>
      <button
        type="button"
        disabled={pending}
        onClick={() => (joined ? leave.mutate() : join.mutate())}
        className={actionButton}
      >
        {pending ? (
          <Loader2 className="size-4 animate-spin" aria-hidden="true" />
        ) : joined ? (
          <UserMinus className="size-4" aria-hidden="true" />
        ) : (
          <UserPlus className="size-4" aria-hidden="true" />
        )}
        {pending ? (joined ? 'Leaving…' : 'Joining…') : joined ? 'Leave' : 'Join'}
      </button>
      {error && <p role="alert" className="text-label text-accent">{error}</p>}
    </div>
  )
}
