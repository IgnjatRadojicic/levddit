import { useCallback } from 'react'
import { useSearchParams } from 'react-router'
import { PostFeed } from '@/features/posts/PostFeed'
import { TopPosts } from '@/features/posts/TopPosts'
import type { TopPeriod } from '@/shared/api/contracts/posts'
import { cn } from '@/shared/lib/cn'

type View = 'recent' | 'top'
const VIEWS: readonly { value: View; label: string }[] = [
  { value: 'recent', label: 'Recent' },
  { value: 'top', label: 'Top 10' },
]
/** Changing a tab or period stays where the reader is, like the directory's view and sort controls. */
const KEEP_SCROLL = { preventScrollReset: true }

/** `/`: the forum's front page — the latest posts, or the top 10 of this week / all time. */
export function HomePage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const view: View = searchParams.get('view') === 'top' ? 'top' : 'recent'
  // Opening the Top tab starts on this week; only ALL is an explicit choice in the URL.
  const period: TopPeriod = searchParams.get('period') === 'ALL' ? 'ALL' : 'WEEK'

  const changeView = useCallback((next: View) => {
    setSearchParams(prev => {
      const params = new URLSearchParams(prev)
      // Each visit to the Top tab starts on this week, so no old period follows the reader around.
      params.delete('period')
      if (next === 'top') params.set('view', 'top')
      else params.delete('view')
      return params
    }, KEEP_SCROLL)
  }, [setSearchParams])

  const changePeriod = useCallback((next: TopPeriod) => {
    setSearchParams(prev => {
      const params = new URLSearchParams(prev)
      if (next === 'WEEK') params.delete('period')
      else params.set('period', 'ALL')
      return params
    }, KEEP_SCROLL)
  }, [setSearchParams])

  return (
    <section aria-labelledby="home-title" className="grid gap-4">
      <header>
        <h1 id="home-title" className="text-h3">Home</h1>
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
      ) : (
        <PostFeed label="Latest posts" emptyText="No posts yet. The first one will show here." />
      )}
    </section>
  )
}
