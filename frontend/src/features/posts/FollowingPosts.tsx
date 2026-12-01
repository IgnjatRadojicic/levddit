import type { FollowingSort } from '@/shared/api/contracts/posts'
import { routes } from '@/shared/config/routes'
import { cn } from '@/shared/lib/cn'
import { Pagination } from '@/shared/ui/Pagination'
import { SegmentedControl } from '@/shared/ui/SegmentedControl'
import { useCurrentUser } from '@/features/users/useCurrentUser'
import { useFollowingPosts } from './hooks'
import { useStayOnExistingPage } from './pastLastPage'
import { PostCard, PostCardSkeleton } from './PostCard'

const PAGE_SIZE = 20
const SORTS: readonly { value: FollowingSort; label: string }[] = [
  { value: 'new', label: 'New' },
  { value: 'top', label: 'Top' },
]

export interface FollowingPostsProps {
  sort: FollowingSort
  onSortChange: (sort: FollowingSort) => void
  page: number
  onPageChange: (page: number) => void
}

/** A page of posts from the caller's joined communities, newest first or by score. Nothing is asked when logged out. */
export function FollowingPosts({ sort, onSortChange, page, onPageChange }: FollowingPostsProps) {
  const { user } = useCurrentUser()
  const enabled = user !== undefined && user !== null
  const { data, error, isPending, isPlaceholderData, refetch } = useFollowingPosts(
    { sort, page, size: PAGE_SIZE }, enabled,
  )
  useStayOnExistingPage(page, data?.totalPages, isPlaceholderData, onPageChange)

  return (
    <section aria-labelledby="following-title" className="grid gap-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h2 id="following-title" className="text-h3">Posts from communities you've joined</h2>
        <SegmentedControl label="Sort" value={sort} options={SORTS} onChange={onSortChange} />
      </div>

      {user === undefined ? (
        <div aria-busy="true" aria-label="Loading posts" className="grid gap-3">
          <PostCardSkeleton />
          <PostCardSkeleton />
          <PostCardSkeleton />
        </div>
      ) : user === null ? (
        <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
          <h3 className="text-h3">Log in to see your communities</h3>
          <p className="mt-2 text-small text-muted">Following shows posts from the communities you've joined.</p>
          <a href={routes.login} className="mt-4 inline-block text-small font-medium text-accent underline underline-offset-4 hover:no-underline">
            Log in
          </a>
        </div>
      ) : isPending || !data ? (
        <div aria-busy="true" aria-label="Loading posts" className="grid gap-3">
          <PostCardSkeleton />
          <PostCardSkeleton />
          <PostCardSkeleton />
        </div>
      ) : error ? (
        <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
          <h3 className="text-h3">Couldn't load posts</h3>
          <p className="mt-2 text-small text-muted">Check your connection and try again.</p>
          <button type="button" onClick={() => void refetch()} className="mt-4 cursor-pointer text-small font-medium text-accent underline underline-offset-2">
            Try again
          </button>
        </div>
      ) : data.content.length === 0 ? (
        <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
          <p className="text-small text-muted">No posts from your communities yet.</p>
          <a href={routes.communities} className="mt-2 inline-block text-small font-medium text-accent underline underline-offset-4 hover:no-underline">
            Discover communities
          </a>
        </div>
      ) : (
        <div className="grid gap-4">
          <ul aria-label="Posts from communities you've joined" aria-busy={isPlaceholderData} className={cn('grid gap-3', isPlaceholderData && 'opacity-60')}>
            {data.content.map(post => (
              <li key={post.id}>
                <PostCard post={post} />
              </li>
            ))}
          </ul>
          <Pagination
            page={page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            itemLabel="posts"
            label="Following pages"
            onChange={onPageChange}
          />
        </div>
      )}
    </section>
  )
}
