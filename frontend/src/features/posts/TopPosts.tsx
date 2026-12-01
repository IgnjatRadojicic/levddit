import type { TopPeriod } from '@/shared/api/contracts/posts'
import { SegmentedControl } from '@/shared/ui/SegmentedControl'
import { useTopPosts } from './hooks'
import { PostCard, PostCardSkeleton } from './PostCard'

const PERIODS: readonly { value: TopPeriod; label: string }[] = [
  { value: 'WEEK', label: 'This week' },
  { value: 'ALL', label: 'All time' },
]

export interface TopPostsProps {
  period: TopPeriod
  onPeriodChange: (period: TopPeriod) => void
}

/** The 10 highest-scoring posts, this week or all time. The endpoint already limits and ranks the list. */
export function TopPosts({ period, onPeriodChange }: TopPostsProps) {
  const { data, error, isPending, refetch } = useTopPosts(period)

  return (
    <section aria-labelledby="top-posts-title" className="grid gap-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h2 id="top-posts-title" className="text-h3">
          {period === 'WEEK' ? 'Top 10 posts this week' : 'Top 10 posts of all time'}
        </h2>
        <SegmentedControl
          label="Period"
          value={period}
          options={PERIODS}
          onChange={onPeriodChange}
        />
      </div>

      {isPending ? (
        <div aria-busy="true" aria-label="Loading top posts" className="grid gap-3">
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
      ) : data.length === 0 ? (
        <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
          <p className="text-small text-muted">
            {period === 'WEEK' ? 'No posts from the last 7 days yet.' : 'No posts yet.'}
          </p>
        </div>
      ) : (
        <ol aria-label="Top 10 posts" className="grid gap-3">
          {data.map((post, index) => (
            <li key={post.id} className="flex gap-3">
              <span aria-hidden="true" className="mt-4 w-5 flex-none text-right text-small font-semibold tabular-nums text-muted">
                {index + 1}
              </span>
              <div className="min-w-0 flex-1">
                <PostCard post={post} />
              </div>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}
