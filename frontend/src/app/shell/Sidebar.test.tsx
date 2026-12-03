import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { MeResponse } from '@/shared/api/contracts/auth'
import type { PageResponse } from '@/shared/api/contracts/common'
import type { CommunityResponse } from '@/shared/api/contracts/communities'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { Sidebar, type SidebarProps } from './Sidebar'

const user: MeResponse = { id: 1, username: 'demo', roles: ['USER'] }
const communities = (count: number): PageResponse<CommunityResponse> => ({
  // A real page holds at most `size` items, even when more exist in later pages.
  content: Array.from({ length: Math.min(count, 10) }, (_, i) => ({ name: `community${i}`, memberCount: i + 1, joined: true })),
  page: 0,
  size: 10,
  totalElements: count,
  totalPages: Math.ceil(count / 10),
})

interface Options {
  me?: MeResponse | null
  joined?: PageResponse<CommunityResponse>
  variant?: SidebarProps['variant']
  fail?: boolean
}

/** Renders with the queries already in the cache, so nothing is fetched. Omitting `me` means "still loading". */
function render({ me = user, joined, variant = 'open', fail = false }: Options = {}) {
  const client = new QueryClient()
  client.setQueryData(queryKeys.me, me)
  if (joined) client.setQueryData(queryKeys.communities.mineList({ page: 0, size: 10 }), joined)
  if (fail) {
    const key = queryKeys.communities.mineList({ page: 0, size: 10 })
    client.setQueryData(key, communities(0)) // creates the query, so its state can be set to error
    client.getQueryCache().find({ queryKey: key })
      ?.setState({ status: 'error', error: new Error('failed'), fetchStatus: 'idle' })
  }
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/']}>
        <Sidebar id="sidebar" variant={variant} onToggle={() => {}} />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('Sidebar', () => {
  it('asks a logged-out visitor to log in, with a plain login link', () => {
    const html = render({ me: null })
    expect(html).toContain('Log in to see your communities.')
    expect(html).toContain(`href="${routes.login}"`)
    expect(html).toContain('aria-controls="sidebar-communities"')
    expect(html).not.toContain('href="/l/community0"')
  })

  it('shows at most ten communities and a link to all of them', () => {
    const html = render({ joined: communities(11) })
    expect(html).toContain('>Your communities</span>')
    expect(html).toContain('aria-expanded="true"')
    expect(html).toContain('id="sidebar-communities"')
    expect(html).toContain('href="/l/community0"')
    expect(html).toContain('href="/l/community9"')
    expect(html).not.toContain('href="/l/community10"')
    expect(html).toContain('See all communities')
    expect(html).toContain(`href="${routes.communitiesJoined}"`)
  })

  it('hides "See all" when every joined community already fits', () => {
    expect(render({ joined: communities(3) })).not.toContain('See all communities')
  })

  it('hides the whole communities section in the rail', () => {
    const html = render({ joined: communities(11), variant: 'rail' })
    expect(html).toContain('href="/"')
    expect(html).toContain('title="Discover"')
    expect(html).not.toContain('Your communities')
    expect(html).not.toContain('href="/l/community0"')
    expect(html).not.toContain('See all communities')
    expect(html).not.toContain('aria-controls="sidebar-communities"')
  })

  it('does not ask for a login in the rail either', () => {
    const html = render({ me: null, variant: 'rail' })
    expect(html).not.toContain('Log in to see your communities.')
    expect(html).not.toContain(`href="${routes.login}"`)
  })

  it('has an empty state when the user has joined none', () => {
    expect(render({ joined: communities(0) })).toContain("You haven&#x27;t joined any communities yet.")
  })

  it('has skeletons while the communities load', () => {
    expect(render({ me: undefined })).toContain('aria-label="Loading your communities"')
  })

  it('offers a retry when the communities fail to load', () => {
    const html = render({ fail: true })
    expect(html).toContain("Couldn&#x27;t load your communities.")
    expect(html).toContain('Try again')
  })
})
