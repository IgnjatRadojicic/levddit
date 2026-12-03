import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { ApiError } from '@/shared/api/errors'
import { queryKeys } from '@/shared/api/queryKeys'
import { CommunityHeader } from './CommunityHeader'

const community = { id: 1, creatorId: 42, name: 'backend', description: null, memberCount: 7, createdAt: '2026-11-20T10:00:00Z', joined: false }

function render(creator?: { username: string }, status?: number) {
  const client = new QueryClient({ defaultOptions: { queries: { retryOnMount: false } } })
  client.setQueryData(queryKeys.me, null)
  if (creator) client.setQueryData(queryKeys.profile.publicById(42), creator)
  if (status) {
    const query = client.getQueryCache().build(client, { queryKey: queryKeys.profile.publicById(42) })
    query.setState({ status: 'error', error: new ApiError({ status, title: 'Error' }) })
  }
  return renderToStaticMarkup(<QueryClientProvider client={client}><MemoryRouter><CommunityHeader community={community} /></MemoryRouter></QueryClientProvider>)
}

describe('community creator', () => {
  it('shows a profile link for the creator', () => {
    const html = render({ username: 'ana' })
    expect(html).toContain('Created by')
    expect(html).toContain('href="/u/ana"')
    expect(html).toContain('u/ana')
  })

  it('distinguishes deleted creators from lookup failures', () => {
    expect(render(undefined, 404)).toContain('[deleted]')
    expect(render(undefined, 500)).toContain('Creator unavailable')
  })

  it('shows the community while the creator loads', () => {
    const html = render()
    expect(html).toContain('l/backend')
    expect(html).toContain('aria-label="Loading creator"')
  })
})
