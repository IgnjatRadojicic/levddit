import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { MeResponse } from '@/shared/api/contracts/auth'
import type { PageResponse } from '@/shared/api/contracts/common'
import type { PostResponse } from '@/shared/api/contracts/posts'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { HomePage } from './HomePage'

function post(id: number, title: string, score: number): PostResponse {
  return {
    id,
    title,
    content: null,
    authorId: 2,
    authorUsername: 'ana',
    communityId: 3,
    communityName: 'frontend',
    score,
    commentCount: 1,
    createdAt: '2026-11-29T09:00:00Z',
    updatedAt: null,
    images: [],
  }
}

function page(content: PostResponse[], pageNumber = 0, totalElements = content.length): PageResponse<PostResponse> {
  return { content, page: pageNumber, size: 20, totalElements, totalPages: Math.max(1, Math.ceil(totalElements / 20)) }
}

interface Seed {
  me?: MeResponse | null
  recent?: PageResponse<PostResponse>
  week?: PostResponse[]
  all?: PostResponse[]
  failed?: boolean
  followingNew?: PageResponse<PostResponse>
  followingTop?: PageResponse<PostResponse>
  followingPage?: number
  followingFailed?: boolean
}

/** Renders with the lists already in the cache, so nothing is fetched. */
function render(url: string, seed: Seed = {}) {
  // Without retryOnMount: false, a seeded error with no data is fetched again on render and shows as loading.
  const client = new QueryClient({ defaultOptions: { queries: { retryOnMount: false } } })
  client.setQueryData(queryKeys.me, seed.me === undefined ? { id: 1, username: 'demo', roles: ['USER'] } : seed.me)
  if (seed.recent) client.setQueryData(queryKeys.posts.list({ page: 0, size: 20 }), seed.recent)
  client.setQueryData(queryKeys.posts.top('WEEK'), seed.week ?? [])
  client.setQueryData(queryKeys.posts.top('ALL'), seed.all ?? [])
  const followingPage = seed.followingPage ?? 0
  client.setQueryData(queryKeys.posts.following({ sort: 'new', page: followingPage, size: 20 }), seed.followingNew ?? page([]))
  client.setQueryData(queryKeys.posts.following({ sort: 'top', page: followingPage, size: 20 }), seed.followingTop ?? page([]))
  if (seed.failed || seed.followingFailed) {
    const queryKey = seed.followingFailed
      ? queryKeys.posts.following({ sort: 'new', page: followingPage, size: 20 })
      : queryKeys.posts.top('WEEK')
    // A failed first load has no data; old cached data would hide a wrong order of the loading/error checks.
    client.getQueryCache().find({ queryKey })
      ?.setState({ status: 'error', data: undefined, error: new Error('failed'), fetchStatus: 'idle' })
  }
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[url]}>
        <HomePage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ranked = [post(1, 'Top by score', 12), post(2, 'Second best', 9), post(3, 'Third best', 5)]

describe('HomePage', () => {
  it('shows the latest posts by default', () => {
    const html = render('/', { recent: page([post(4, 'Latest one', 0)]) })
    expect(html).toContain('<h1 id="home-title" class="text-h2">Home</h1>')
    expect(html).toContain('Explore the latest posts, top discussions, and posts from your communities.')
    expect(html).toMatch(/aria-pressed="true"[^>]*>Recent</)
    expect(html).toMatch(/aria-pressed="false"[^>]*>Top 10</)
    expect(html).toContain('Latest posts')
    expect(html).toContain('Latest one')
    expect(html).not.toContain('Top 10 posts this week')
  })

  it('opens the Top tab on this week when the URL has no period', () => {
    const html = render('/?view=top', { week: ranked })
    expect(html).toMatch(/aria-pressed="true"[^>]*>Top 10</)
    expect(html).toContain('Top 10 posts this week')
    expect(html).toContain('>Period</legend>')
    expect(html).toMatch(/<input[^>]*checked[^>]*value="WEEK"/)
    expect(html.indexOf('Top by score')).toBeLessThan(html.indexOf('Second best'))
    expect(html.indexOf('Second best')).toBeLessThan(html.indexOf('Third best'))
    expect(html).toContain('aria-label="Top 10 posts"')
  })

  it('shows the all-time list when the URL asks for it', () => {
    const html = render('/?view=top&period=ALL', { all: ranked })
    expect(html).toContain('Top 10 posts of all time')
    expect(html).toMatch(/<input[^>]*checked[^>]*value="ALL"/)
    expect(html).toContain('Top by score')
  })

  it('has an empty state for a week with no posts', () => {
    expect(render('/?view=top')).toContain('No posts from the last 7 days yet.')
  })

  it('offers a retry when the top posts fail to load', () => {
    const html = render('/?view=top', { failed: true })
    expect(html).toContain("Couldn&#x27;t load posts")
    expect(html).toContain('Try again')
  })

  it('opens the Following tab on New by default', () => {
    const html = render('/?view=following', { followingNew: page(ranked) })
    expect(html).toMatch(/aria-pressed="true"[^>]*>Following</)
    expect(html).toMatch(/<input[^>]*checked[^>]*value="new"/)
    expect(html).toContain('id="following-title"')
    expect(html.indexOf('Top by score')).toBeLessThan(html.indexOf('Second best'))
  })

  it('shows the score-ranked Following list when sort=top', () => {
    const html = render('/?view=following&sort=top', { followingTop: page(ranked) })
    expect(html).toMatch(/<input[^>]*checked[^>]*value="top"/)
    expect(html).toContain('aria-label="Posts from communities you&#x27;ve joined"')
    expect(html).toContain('Top by score')
  })

  it('paginates the Following feed from the URL', () => {
    const html = render('/?view=following&page=1', {
      followingPage: 1,
      followingNew: page([post(5, 'Later one', 1)], 1, 21),
    })
    expect(html).toContain('Page 2 of 2 · 21 posts')
    expect(html).toContain('Later one')
  })

  it('asks a logged-out visitor to log in instead of loading a feed', () => {
    const html = render('/?view=following', { me: null })
    expect(html).toContain('Log in to see your communities')
    expect(html).toContain(`href="${routes.login}"`)
  })

  it('has an empty state when none of the joined communities has posts', () => {
    expect(render('/?view=following')).toContain('No posts from your communities yet.')
  })

  it('offers a retry when the Following feed fails to load', () => {
    expect(render('/?view=following', { followingFailed: true })).toContain('Try again')
  })
})
