import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Route, Routes } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/shared/api/errors'
import { PublicProfilePage } from './PublicProfilePage'

const query = vi.hoisted(() => ({
  result: {} as Record<string, unknown>,
  /** What the posts list under the profile gets. */
  posts: {} as Record<string, unknown>,
  /** What the karma next to the username gets. */
  karma: {} as Record<string, unknown>,
  karmaKeys: [] as unknown[],
  keys: [] as unknown[],
  postKeys: [] as unknown[],
}))

// One fake for every query on the page: the profile, its karma, its posts list, and who is logged in (for the vote arrows).
vi.mock('@tanstack/react-query', () => ({
  keepPreviousData: undefined,
  useMutation: () => ({}),
  useQueryClient: () => ({}),
  useQuery: (options: { queryKey: readonly unknown[] }) => {
    const [kind] = options.queryKey
    if (kind === 'me') return { data: null, isPending: false }
    if (kind === 'posts') { query.postKeys.push(options.queryKey); return query.posts }
    if (kind === 'profile' && options.queryKey[1] === 'karma') { query.karmaKeys.push(options.queryKey); return query.karma }
    query.keys.push(options.queryKey)
    return query.result
  },
}))

function render(username = 'ana') {
  return renderToStaticMarkup(
    <MemoryRouter initialEntries={[`/u/${username}`]}>
      <Routes><Route path="/u/:username" element={<PublicProfilePage />} /></Routes>
    </MemoryRouter>,
  )
}

beforeEach(() => {
  query.result = {}; query.posts = { isPending: true }; query.karma = { isPending: true }
  query.keys = []; query.postKeys = []; query.karmaKeys = []
})

describe('PublicProfilePage', () => {
  it('shows the loaded public identity', () => {
    query.result = { data: { username: 'ana', firstName: 'Ana', lastName: 'Jovanovic', createdAt: '2026-01-01T00:00:00Z' } }
    const html = render()
    expect(html).toContain('Ana Jovanovic')
    expect(html).toContain('u/ana')
    expect(html).toContain('<title>u/ana | Levddit</title>')
    expect(html).toContain('property="og:type" content="profile"')
    expect(html).toContain('View u/ana&#x27;s public profile and posts on Levddit.')
  })

  it('shows karma next to the username, asked for by the address\'s username', () => {
    query.result = { data: { username: 'ana', firstName: 'Ana', lastName: 'Jovanovic', createdAt: '2026-01-01T00:00:00Z' } }
    query.karma = { data: { username: 'Ana', postKarma: 7, commentKarma: 5, karma: 12 }, isPending: false }
    const html = render('Ana')
    expect(html).toContain('12 karma')
    expect(query.karmaKeys).toContainEqual(['profile', 'karma', 'ana'])
  })

  it('still shows the profile when karma fails', () => {
    query.result = { data: { username: 'ana', firstName: 'Ana', lastName: 'Jovanovic', createdAt: '2026-01-01T00:00:00Z' } }
    query.karma = { error: new Error('failed'), isPending: false }
    const html = render()
    expect(html).toContain('Ana Jovanovic')
    expect(html).not.toContain('karma')
  })

  it('lists the user\'s posts under the profile, or says there are none', () => {
    query.result = { data: { username: 'ana', firstName: 'Ana', lastName: 'Jovanovic', createdAt: '2026-01-01T00:00:00Z' } }
    query.posts = {
      data: {
        content: [{
          id: 9, title: 'Release notes', content: null, authorId: 5, authorUsername: 'ana', communityId: 1,
          communityName: 'backend', score: 2, commentCount: 0, createdAt: '2026-11-29T10:00:00Z', updatedAt: null, images: [],
        }],
        page: 0, size: 20, totalElements: 1, totalPages: 1,
      },
    }
    const html = render()
    expect(html).toMatch(/Posts by u\/(<!-- -->)?ana/)
    expect(html).toContain('<ul aria-label="Posts by u/ana"')
    expect(html).toContain('Release notes')

    query.posts = { data: { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 } }
    expect(render()).toContain('u/ana hasn&#x27;t posted yet.')
  })

  it('asks for the posts by username while the profile is still loading', () => {
    query.result = { isPending: true }
    const html = render('Ana')
    expect(html).toContain('aria-label="Loading profile"')
    expect(html).toContain('<title>Public profile | Levddit</title>')
    expect(html).toContain('aria-label="Loading posts"')
    expect(query.postKeys).toEqual([['posts', 'list', { communityId: undefined, authorUsername: 'Ana', page: 0, size: 20 }]])
  })

  it('shows no posts for a missing user', () => {
    query.result = { error: new ApiError({ status: 404, title: 'Not Found' }) }
    expect(render()).not.toContain('Posts by')
  })

  it('shows an unavailable message and home link for a missing user', () => {
    query.result = { error: new ApiError({ status: 404, title: 'Not Found' }) }
    const html = render()
    expect(html).toContain('This user is unavailable')
    expect(html).toContain('<meta name="robots" content="noindex, follow"/>')
    expect(html).toContain('href="/"')
  })

  it('offers retry for a network error', () => {
    query.result = { error: new TypeError('Network error'), refetch: vi.fn() }
    const html = render()
    expect(html).toContain('Couldn&#x27;t load this profile')
    expect(html).toContain('Try again')
    expect(html).not.toContain('name="robots"')
  })

  it('uses a separate query key for each user', () => {
    query.result = { isPending: true }
    render('Ana')
    render('marko')
    expect(query.keys).toEqual([['profile', 'public', 'ana'], ['profile', 'public', 'marko']])
  })
})
