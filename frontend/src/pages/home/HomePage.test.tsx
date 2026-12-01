import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { PageResponse } from '@/shared/api/contracts/common'
import type { PostResponse } from '@/shared/api/contracts/posts'
import { queryKeys } from '@/shared/api/queryKeys'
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

function page(content: PostResponse[]): PageResponse<PostResponse> {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: 1 }
}

interface Seed {
  recent?: PageResponse<PostResponse>
  week?: PostResponse[]
  all?: PostResponse[]
  failed?: boolean
}

/** Renders with the lists already in the cache, so nothing is fetched. */
function render(url: string, seed: Seed = {}) {
  const client = new QueryClient()
  client.setQueryData(queryKeys.me, { id: 1, username: 'demo', roles: ['USER'] })
  if (seed.recent) client.setQueryData(queryKeys.posts.list({ page: 0, size: 20 }), seed.recent)
  client.setQueryData(queryKeys.posts.top('WEEK'), seed.week ?? [])
  client.setQueryData(queryKeys.posts.top('ALL'), seed.all ?? [])
  if (seed.failed) {
    const queryKey = queryKeys.posts.top('WEEK')
    client.getQueryCache().find({ queryKey })
      ?.setState({ status: 'error', error: new Error('failed'), fetchStatus: 'idle' })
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
})
