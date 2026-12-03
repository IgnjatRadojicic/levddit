import { useCallback } from 'react'
import { useSearchParams } from 'react-router'
import { FollowingPosts } from '@/features/posts/FollowingPosts'
import { PostFeed } from '@/features/posts/PostFeed'
import { TopPosts } from '@/features/posts/TopPosts'
import type { FollowingSort, TopPeriod } from '@/shared/api/contracts/posts'
import { useUrlPage } from '@/shared/hooks/useUrlPage'
import { cn } from '@/shared/lib/cn'
import { PageMetadata } from '@/shared/seo/PageMetadata'

type View = 'recent' | 'top' | 'following'
const VIEWS: readonly { value: View; label: string }[] = [
  { value: 'recent', label: 'Recent' },
  { value: 'top', label: 'Top 10' },
  { value: 'following', label: 'Following' },
]
/** Changing a tab, period or sort stays where the reader is, like the directory's view and sort controls. */
const KEEP_SCROLL = { preventScrollReset: true }
const scrollToTop = () => window.scrollTo({ top: 0 })

/** `/`: latest posts, the top 10, or posts from communities the reader has joined. */
export function HomePage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const [page, setPage] = useUrlPage(scrollToTop)
  const rawView = searchParams.get('view')
  const view: View = rawView === 'top' || rawView === 'following' ? rawView : 'recent'
  // Opening the Top tab starts on this week; only ALL is an explicit choice in the URL.
  const period: TopPeriod = searchParams.get('period') === 'ALL' ? 'ALL' : 'WEEK'
  // The Following tab starts on New; only Top is an explicit choice in the URL.
  const sort: FollowingSort = searchParams.get('sort') === 'top' ? 'top' : 'new'

  const changeView = useCallback((next: View) => {
    setSearchParams(prev => {
      const params = new URLSearchParams(prev)
      // Each tab starts at its own first page, with only its own controls in the URL.
      params.delete('period')
      params.delete('sort')
      params.delete('page')
      if (next === 'recent') params.delete('view')
      else params.set('view', next)
      return params
    }, KEEP_SCROLL)
  }, [setSearchParams])

  const changePeriod = useCallback((next: TopPeriod) => {
    setSearchParams(prev => {
      const params = new URLSearchParams(prev)
      params.delete('page')
      if (next === 'WEEK') params.delete('period')
      else params.set('period', 'ALL')
      return params
    }, KEEP_SCROLL)
  }, [setSearchParams])

  const changeSort = useCallback((next: FollowingSort) => {
    setSearchParams(prev => {
      const params = new URLSearchParams(prev)
      params.delete('page')
      if (next === 'new') params.delete('sort')
      else params.set('sort', 'top')
      return params
    }, KEEP_SCROLL)
  }, [setSearchParams])

  return (
    <section aria-labelledby="home-title" className="grid gap-4">
      <PageMetadata title="Home" description="Discover the latest posts and discussions from Levi9 communities on Levddit." />
      <header>
        <h1 id="home-title" className="text-h2">Home</h1>
        <p className="mt-1 text-small text-muted">Explore the latest posts, top discussions, and posts from your communities.</p>
        <div role="group" aria-label="Show" className="mt-3 flex flex-wrap gap-1">
          {VIEWS.map(option => (
            <button
              key={option.value}
              type="button"
              aria-pressed={view === option.value}
              onClick={() => changeView(option.value)}
              className={cn(
                'cursor-pointer rounded-btn px-3 py-1.5 text-small font-medium',
                view === option.value ? 'bg-surface text-ink' : 'text-muted hover:bg-surface hover:text-ink',
              )}
            >
              {option.label}
            </button>
          ))}
        </div>
      </header>

      {view === 'top' ? (
        <TopPosts period={period} onPeriodChange={changePeriod} />
      ) : view === 'following' ? (
        <FollowingPosts sort={sort} onSortChange={changeSort} page={page} onPageChange={setPage} />
      ) : (
        <PostFeed label="Latest posts" emptyText="No posts yet. The first one will show here." />
      )}
    </section>
  )
}
