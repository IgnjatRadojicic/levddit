import { useState, type FormEvent, type KeyboardEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus, Trash2 } from 'lucide-react'
import { Link } from 'react-router'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { deactivateCommunity, updateCommunityDescription } from '@/shared/api/communities'
import type { CommunityDetailResponse } from '@/shared/api/contracts/communities'
import { getPublicUserProfileById } from '@/shared/api/profile'
import { isApiError } from '@/shared/api/errors'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'
import { Button } from '@/shared/ui/Button'
import { Modal } from '@/shared/ui/Modal'
import { Notice } from '@/shared/ui/Notice'
import { TextArea } from '@/shared/ui/TextArea'
import { CommunityAvatar } from './CommunityAvatar'
import { CommunityMembershipButton } from './JoinCommunityButton'

const DESCRIPTION_MAX = 2000
const iconAction = 'grid size-8 flex-none cursor-pointer place-items-center rounded-btn text-muted hover:bg-surface hover:text-ink'

export interface CommunityHeaderProps {
  community: CommunityDetailResponse
  /** After a shut-down the page keeps this header but drops the actions. */
  shutDown?: boolean
  onShutDown?: () => void
}

/**
 * The community's header, like the profile's: the name and description sit together, and an admin's
 * edit turns that description into a form in place (not a popup). The warning for a shut-down uses the
 * shared confirmation modal: the action is permanent, but it is worth pausing for.
 */
export function CommunityHeader({ community, shutDown = false, onShutDown }: CommunityHeaderProps) {
  const { user } = useCurrentUser()
  const client = useQueryClient()
  const creator = useQuery({
    queryKey: queryKeys.profile.publicById(community.creatorId),
    queryFn: () => getPublicUserProfileById(community.creatorId),
  })
  const isAdmin = user?.roles.includes('ADMIN') ?? false
  const [editing, setEditing] = useState(false)
  const [description, setDescription] = useState(community.description ?? '')
  const [message, setMessage] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)

  const save = useMutation({
    mutationFn: () => updateCommunityDescription(community.name, { description }),
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: queryKeys.communities.all })
      setEditing(false)
    },
    onError: () => setMessage("Couldn't save the description. Try again."),
  })

  const deactivate = useMutation({
    mutationFn: () => deactivateCommunity(community.name),
    onSuccess: () => {
      // Every cached view of this community changes, including the feed. Inactive queries are marked
      // stale here and refetch when their screen mounts again (e.g. Back to the homepage).
      void client.invalidateQueries({ queryKey: queryKeys.communities.lists })
      void client.invalidateQueries({ queryKey: queryKeys.posts.all })
      void client.invalidateQueries({ queryKey: queryKeys.admin.posts })
      setConfirming(false)
      onShutDown?.()
    },
    onError: () => setMessage("Couldn't shut down the community. Try again."),
  })

  function openEditor() {
    setDescription(community.description ?? '')
    setMessage(null)
    setEditing(true)
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setMessage(null)
    save.mutate()
  }

  function onEscape(event: KeyboardEvent<HTMLElement>, close: () => void) {
    if (event.key !== 'Escape') return
    event.preventDefault()
    close()
  }

  return (
    <>
      <header className="flex flex-wrap items-start gap-4 rounded-lg border border-line bg-bg p-card-pad">
        <CommunityAvatar name={community.name} size="md" />
        <div className="min-w-0 flex-1">
          <h1 id="community-title" className="truncate text-h3">l/{community.name}</h1>
          {editing ? (
            <form onSubmit={submit} className="mt-2 grid gap-2">
              <TextArea
                label="Description"
                rows={3}
                value={description}
                maxLength={DESCRIPTION_MAX}
                disabled={save.isPending}
                onChange={event => setDescription(event.target.value)}
                onKeyDown={event => onEscape(event, () => setEditing(false))}
              />
              <div className="flex flex-wrap gap-2">
                <Button type="submit" disabled={save.isPending} onKeyDown={event => onEscape(event, () => setEditing(false))}>
                  {save.isPending ? 'Saving…' : 'Save'}
                </Button>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => setEditing(false)}
                  disabled={save.isPending}
                  onKeyDown={event => onEscape(event, () => setEditing(false))}
                >
                  Cancel
                </Button>
              </div>
              <p role="status" className={cn('text-small font-medium text-accent', message ? '' : 'sr-only')}>{message ?? ''}</p>
            </form>
          ) : (
            <>
              {community.description && !shutDown && <p className="mt-1 text-small text-muted">{community.description}</p>}
              <p className="mt-1 text-label text-muted">
                {community.memberCount} member{community.memberCount === 1 ? '' : 's'}
                {shutDown && ' · Shut down'}
              </p>
              <p className="mt-1 text-label text-muted">
                Created by{' '}
                {creator.isPending ? (
                  <span role="status" aria-label="Loading creator" className="inline-block h-3 w-20 animate-pulse rounded-sm bg-surface align-middle" />
                ) : creator.data ? (
                  <Link to={routes.user(creator.data.username)} className="hover:underline">u/{creator.data.username}</Link>
                ) : isApiError(creator.error) && creator.error.status === 404 ? '[deleted]' : 'Creator unavailable'}
              </p>
            </>
          )}
        </div>
        {!shutDown && !editing && (
          <div className="flex flex-none items-center gap-2">
            {isAdmin && (
              <>
                <button type="button" aria-label="Edit description" onClick={openEditor} className={iconAction}>
                  <Pencil className="size-4" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  aria-label="Deactivate community"
                  onClick={() => { setMessage(null); setConfirming(true) }}
                  className={iconAction}
                >
                  <Trash2 className="size-4" aria-hidden="true" />
                </button>
              </>
            )}
            <CommunityMembershipButton name={community.name} />
            <Link
              to={routes.submit(community.name)}
              className="flex flex-none items-center gap-1.5 self-start rounded-btn bg-action px-3 py-2 text-small font-medium text-action-ink hover:opacity-90"
            >
              <Plus className="size-4" aria-hidden="true" /> Create post
            </Link>
          </div>
        )}
      </header>

      {confirming && (
        <Modal title={`Shut down l/${community.name}?`} onClose={() => setConfirming(false)} busy={deactivate.isPending}>
          <div className="grid gap-5">
            <div className="text-small text-muted">
              The community will be hidden and its posts removed from every feed. This cannot be undone.
            </div>
            {message && <Notice tone="error">{message}</Notice>}
            <div className="flex flex-wrap justify-end gap-3">
              <Button type="button" variant="secondary" onClick={() => setConfirming(false)} disabled={deactivate.isPending}>
                Cancel
              </Button>
              <Button type="button" variant="danger" onClick={() => deactivate.mutate()} disabled={deactivate.isPending}>
                {deactivate.isPending ? 'Shutting down…' : 'Shut down community'}
              </Button>
            </div>
          </div>
        </Modal>
      )}
    </>
  )
}
