import { useCallback, useState, type FormEvent } from 'react'
import { useComments, useCreateComment, useRemoveComment } from '@/features/posts/hooks'
import { CONTENT_MAX } from '@/features/posts/messages'
import { useStayOnExistingPage } from '@/features/posts/pastLastPage'
import { UserAvatar } from '@/features/users/UserAvatar'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import type { CommentResponse } from '@/shared/api/contracts/posts'
import { isApiError } from '@/shared/api/errors'
import { routes } from '@/shared/config/routes'
import { useUrlPage } from '@/shared/hooks/useUrlPage'
import { cn } from '@/shared/lib/cn'
import { relativeTime } from '@/shared/lib/relativeTime'
import { Pagination } from '@/shared/ui/Pagination'

const PAGE_SIZE = 20

export interface CommentListProps {
  postId: number
  /** The post's author: their comments are marked OP. */
  postAuthorId: number
  /** The post's own count, for the heading while the first page loads. */
  commentCount: number
  className?: string
}

/**
 * A post's comments: a flat list, newest first, 20 a page with the page in the URL.
 */
export function CommentList({ postId, postAuthorId, commentCount, className }: CommentListProps) {
  const scrollToComments = useCallback(() => document.getElementById('comments')?.scrollIntoView(), [])
  const [page, setPage] = useUrlPage(scrollToComments)
  const { data, error, isPending, isPlaceholderData, refetch } = useComments(postId, page, PAGE_SIZE)
  useStayOnExistingPage(page, data?.totalPages, isPlaceholderData, setPage)
  const total = data?.totalElements ?? commentCount
  const { user } = useCurrentUser()

  return (
    <section id="comments" aria-labelledby="comments-title" className={cn('grid scroll-mt-20 gap-4', className)}>
      <h2 id="comments-title" className="font-text text-(length:--t-card) leading-[1.3] font-semibold text-ink">
        {total} {total === 1 ? 'comment' : 'comments'}
      </h2>

      {user === null ? (
        <p className="text-small text-muted"><a href={routes.login} className="text-accent underline">Log in</a> to comment.</p>
      ) : user ? (
        <CommentForm postId={postId} onCreated={() => setPage(0)} />
      ) : null}

      {isPending ? (
        <div aria-busy="true" aria-label="Loading comments" className="grid gap-5">
          {[0, 1].map(i => (
            <div key={i} className="grid grid-cols-[32px_minmax(0,1fr)] gap-x-3">
              <span className="size-8 animate-pulse rounded-full bg-surface" />
              <span className="grid gap-2 pt-1">
                <span className="h-3 w-40 animate-pulse rounded-sm bg-surface" />
                <span className="h-3 w-full animate-pulse rounded-sm bg-surface" />
              </span>
            </div>
          ))}
        </div>
      ) : error ? (
        <div className="py-4 text-center">
          <p className="text-small text-muted">Couldn't load the comments.</p>
          <button type="button" onClick={() => void refetch()} className="mt-2 cursor-pointer text-small font-medium text-accent underline underline-offset-2">
            Try again
          </button>
        </div>
      ) : data.content.length === 0 ? (
        <p className="py-4 text-center text-small text-muted">No comments yet.</p>
      ) : (
        <>
          <ul aria-busy={isPlaceholderData} className={cn('grid', isPlaceholderData && 'opacity-60')}>
            {data.content.map(comment => (
              <li key={comment.id} className="group">
                <CommentItem comment={comment} byPostAuthor={comment.authorId === postAuthorId} canRemove={!!user && (user.id === comment.authorId || user.roles.includes('ADMIN'))} />
              </li>
            ))}
          </ul>
          <Pagination
            page={page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            itemLabel="comments"
            label="Comment pages"
            onChange={setPage}
          />
        </>
      )}
    </section>
  )
}

function commentError(error: unknown, action: 'create' | 'remove'): string {
  if (isApiError(error)) {
    if (error.status === 401) return 'Your session ended. Log in again.'
    if (action === 'create' && error.errorType === 'NOT_COMMUNITY_MEMBER') return 'Join the community before commenting.'
    if (error.status === 403) return action === 'create' ? 'You cannot comment on this post.' : 'You cannot remove this comment.'
    if (error.status === 404) return 'This post or comment is no longer available.'
    if (error.status === 400) return error.errors[0]?.message ?? 'Check your comment and try again.'
    if (error.errorType === 'COMMUNITY_UNAVAILABLE') return 'This community is unavailable for new comments.'
    if (error.errorType === 'COMMUNITY_SERVICE_UNAVAILABLE') return 'Communities cannot be checked right now. Try again.'
  }
  return `Couldn't ${action === 'create' ? 'add' : 'remove'} the comment. Try again.`
}

function CommentForm({ postId, onCreated }: { postId: number; onCreated: () => void }) {
  const [content, setContent] = useState('')
  const [validationError, setValidationError] = useState('')
  const create = useCreateComment(postId)

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!content.trim()) {
      setValidationError('Write a comment first.')
      return
    }
    if (content.length > CONTENT_MAX) {
      setValidationError(`Comments can be at most ${CONTENT_MAX.toLocaleString()} characters.`)
      return
    }
    setValidationError('')
    create.mutate({ content }, { onSuccess: () => { setContent(''); onCreated() } })
  }

  return (
    <form onSubmit={submit} className="grid gap-2">
      <label htmlFor="comment-content" className="text-small font-medium text-ink">Add a comment</label>
      <textarea id="comment-content" value={content} onChange={event => { setContent(event.target.value); setValidationError(''); create.reset() }} maxLength={CONTENT_MAX} rows={3} disabled={create.isPending} className="w-full rounded-md border border-line bg-bg p-3 text-small text-ink" />
      {(validationError || create.error) && <p role="alert" className="text-small text-accent">{validationError || commentError(create.error, 'create')}</p>}
      <button type="submit" disabled={create.isPending} className="justify-self-start rounded-btn bg-action px-4 py-2 text-small font-medium text-action-ink disabled:opacity-60">
        {create.isPending ? 'Posting…' : 'Comment'}
      </button>
    </form>
  )
}

/**
 * One comment as a row, not a box: the avatar with a thin line running down beside the text, then who and when,
 * the text and its score. The post's author is marked OP.
 */
function CommentItem({ comment, byPostAuthor, canRemove }: { comment: CommentResponse; byPostAuthor: boolean; canRemove: boolean }) {
  const [confirming, setConfirming] = useState(false)
  const remove = useRemoveComment()
  return (
    <article aria-label={`Comment by ${comment.authorUsername}`} className="grid grid-cols-[32px_minmax(0,1fr)] gap-x-3">
      <div className="flex flex-col items-center">
        <UserAvatar username={comment.authorUsername} />
        <span aria-hidden="true" className="mt-1.5 w-px flex-1 bg-line group-last:hidden" />
      </div>
      <div className="grid min-w-0 gap-1 pb-5 group-last:pb-0">
        <div className="flex min-h-8 flex-wrap items-center gap-x-1.5 text-label text-muted">
          <span className="truncate font-semibold text-ink">{comment.authorUsername}</span>
          {byPostAuthor && (
            <span title="Wrote the post" className="font-semibold text-accent">
              OP<span className="sr-only"> (wrote the post)</span>
            </span>
          )}
          <span aria-hidden="true">·</span>
          <time dateTime={comment.createdAt} title={new Date(comment.createdAt).toLocaleString()}>
            {relativeTime(comment.createdAt)}
          </time>
          {comment.updatedAt && (
            <>
              <span aria-hidden="true">·</span>
              <span title={new Date(comment.updatedAt).toLocaleString()}>Edited {relativeTime(comment.updatedAt)}</span>
            </>
          )}
        </div>
        <p className="text-small whitespace-pre-line break-words text-ink">{comment.content}</p>
        <p className="text-label text-muted">
          {comment.score} {comment.score === 1 || comment.score === -1 ? 'point' : 'points'}
        </p>
        {canRemove && (confirming ? (
          <div role="group" aria-label="Remove this comment?" className="flex flex-wrap items-center gap-2 text-small">
            <span>Remove this comment?</span>
            <button type="button" disabled={remove.isPending} onClick={() => { setConfirming(false); remove.reset() }} className="underline">Cancel</button>
            <button type="button" disabled={remove.isPending} onClick={() => remove.mutate(comment.id)} className="text-accent underline">{remove.isPending ? 'Removing…' : 'Remove comment'}</button>
          </div>
        ) : <button type="button" onClick={() => setConfirming(true)} className="justify-self-start text-label text-muted underline">Remove</button>)}
        {remove.error && <p role="alert" className="text-small text-accent">{commentError(remove.error, 'remove')}</p>}
      </div>
    </article>
  )
}
