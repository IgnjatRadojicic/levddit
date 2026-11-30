import { useIsFetching, useIsMutating, useMutation, useQueryClient, type QueryKey } from '@tanstack/react-query'
import { ArrowBigDown, ArrowBigUp } from 'lucide-react'
import { nextVote, scoreWith } from '@/features/posts/vote'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import type { PageResponse, VoteValue } from '@/shared/api/contracts/common'
import type { CommentResponse } from '@/shared/api/contracts/posts'
import { unvoteComment, voteComment } from '@/shared/api/posts'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'

const arrow = 'grid size-8 place-items-center rounded-full transition-colors'
type Snapshot = [QueryKey, { score: number; myVote: VoteValue | null }][]

/** Voting writes optimistically into each cached page containing this comment. */
export function CommentVote({ comment }: { comment: CommentResponse }) {
  const client = useQueryClient()
  const { user } = useCurrentUser()
  const prefix = queryKeys.posts.commentPages(comment.postId)
  const mutationKey = [...queryKeys.posts.commentVotes(comment.postId), comment.id]
  // Lock the post's vote controls until its comment pages have reconciled with the server.
  const voting = useIsMutating({ mutationKey: queryKeys.posts.commentVotes(comment.postId) }) > 0
  const refreshing = useIsFetching({ queryKey: prefix }) > 0
  const pending = voting || refreshing
  const mutation = useMutation<void, Error, VoteValue | null, Snapshot>({
    mutationKey,
    mutationFn: value => value === null ? unvoteComment(comment.id) : voteComment(comment.id, value),
    onMutate: async value => {
      await client.cancelQueries({ queryKey: prefix })
      const snapshots: Snapshot = []
      for (const [key, page] of client.getQueriesData<PageResponse<CommentResponse>>({ queryKey: prefix })) {
        const existing = page?.content.find(item => item.id === comment.id)
        if (!existing) continue
        snapshots.push([key, { score: existing.score, myVote: existing.myVote }])
        client.setQueryData<PageResponse<CommentResponse>>(key, previous => previous && ({
          ...previous,
          content: previous.content.map(item => item.id === comment.id
            ? { ...item, score: scoreWith(item.score, item.myVote ?? null, value), myVote: value }
            : item),
        }))
      }
      return snapshots
    },
    onError: (_error, _value, snapshots) => {
      // Restore only this comment: another comment on the same page may be changing too.
      for (const [key, previous] of snapshots ?? []) {
        client.setQueryData<PageResponse<CommentResponse>>(key, page => page && ({
          ...page,
          content: page.content.map(item => item.id === comment.id ? { ...item, ...previous } : item),
        }))
      }
    },
    onSuccess: () => {
      void client.invalidateQueries({ queryKey: queryKeys.profile.karma(comment.authorUsername) })
    },
    onSettled: () => {
      // Do not let a refetch overwrite another comment's still-pending optimistic update.
      if (client.isMutating({ mutationKey: queryKeys.posts.commentVotes(comment.postId) }) === 1) {
        void client.invalidateQueries({ queryKey: prefix })
      }
    },
  })

  const vote = comment.myVote ?? null
  const score = comment.score
  const scoreText = <span className={cn('min-w-6 text-center font-medium tabular-nums', vote === null ? 'text-ink' : 'text-accent')}>{score}</span>

  if (!user) {
    return <div className="flex items-center gap-0.5" aria-label={`${score} points`} role="group">
      <a href={routes.login} aria-label="Log in to upvote" className={cn(arrow, 'text-muted hover:bg-surface hover:text-accent')}><ArrowBigUp className="size-5" aria-hidden="true" /></a>
      {scoreText}
      <a href={routes.login} aria-label="Log in to downvote" className={cn(arrow, 'text-muted hover:bg-surface hover:text-accent')}><ArrowBigDown className="size-5" aria-hidden="true" /></a>
    </div>
  }

  const own = user.id === comment.authorId
  return <div className="flex items-center gap-2">
    <div className="flex items-center gap-0.5" aria-label={`${score} points`} role="group">
      {([1, -1] as const).map((value, index) => {
        const Icon = value === 1 ? ArrowBigUp : ArrowBigDown
        const pressed = vote === value
        return <span key={value} className="contents">
          {index === 1 && scoreText}
          <button type="button" aria-label={value === 1 ? 'Upvote' : 'Downvote'} aria-pressed={pressed}
            disabled={own || pending} title={own ? "You can't vote on your own comment" : undefined}
            onClick={() => mutation.mutate(nextVote(vote, value))}
            className={cn(arrow, 'cursor-pointer disabled:cursor-not-allowed disabled:opacity-40', pressed ? 'text-accent' : 'text-muted enabled:hover:bg-surface enabled:hover:text-accent')}>
            <Icon className="size-5" fill={pressed ? 'currentColor' : 'none'} aria-hidden="true" />
          </button>
        </span>
      })}
    </div>
    <span role="status" className="text-label text-accent">{mutation.isError ? "Couldn't vote, try again" : ''}</span>
  </div>
}
