import { renderToStaticMarkup } from 'react-dom/server'
import { MemoryRouter, Route, Routes } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/shared/api/errors'
import { CommunityPage } from './CommunityPage'

const state = vi.hoisted(() => ({ community: {} as Record<string, unknown> }))
vi.mock('@/features/communities/hooks', () => ({
  useCommunity: () => state.community,
  useInactiveCommunity: () => ({}),
}))
vi.mock('@/features/users/useCurrentUser', () => ({ useCurrentUser: () => ({ user: null }) }))
vi.mock('@/features/communities/CommunityHeader', () => ({ CommunityHeader: () => <div>Community header</div> }))
vi.mock('@/features/posts/PostFeed', () => ({ PostFeed: () => <div>Posts</div> }))

function render() {
  return renderToStaticMarkup(
    <MemoryRouter initialEntries={['/l/frontEND']}>
      <Routes><Route path="/l/:name" element={<CommunityPage />} /></Routes>
    </MemoryRouter>,
  )
}

beforeEach(() => { state.community = {} })

describe('community metadata', () => {
  it('uses the public description and stored community name', () => {
    state.community = { data: { id: 1, name: 'frontend', description: 'Web\n    development & design' } }
    const html = render()
    expect(html).toContain('<title>l/frontend | Levddit</title>')
    expect(html).toContain('Web development &amp; design')
    expect(html).toContain('/l/frontend')
  })

  it('uses a fallback for empty descriptions and generic data while loading', () => {
    state.community = { data: { id: 1, name: 'frontend', description: '' } }
    expect(render()).toContain('Explore posts and discussions in l/frontend on Levddit.')
    state.community = { isPending: true }
    const html = render()
    expect(html).toContain('<title>Community | Levddit</title>')
    expect(html).not.toContain('l/frontend | Levddit')
  })

  it('keeps missing pages noindex but not temporary failures', () => {
    state.community = { error: new ApiError({ status: 404 }) }
    expect(render()).toContain('name="robots" content="noindex, follow"')
    state.community = { error: new TypeError('Network error'), refetch: vi.fn() }
    expect(render()).not.toContain('name="robots"')
  })
})
