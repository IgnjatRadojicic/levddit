import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import type { KarmaResponse } from '@/shared/api/contracts/profile'
import { queryKeys } from '@/shared/api/queryKeys'
import { KarmaStat } from './KarmaStat'

/** Renders with the karma already in the cache (or failed), so nothing is fetched. */
function render(karma?: KarmaResponse, fail = false) {
  // retryOnMount off: otherwise a cached failure renders as a fresh attempt (loading) instead of the error.
  const client = new QueryClient({ defaultOptions: { queries: { retryOnMount: false } } })
  if (karma) client.setQueryData(queryKeys.profile.karma('ana'), karma)
  if (fail) {
    client.getQueryCache().build(client, { queryKey: queryKeys.profile.karma('ana') })
      .setState({ status: 'error', error: new Error('failed'), fetchStatus: 'idle' })
  }
  return renderToStaticMarkup(
    <QueryClientProvider client={client}>
      <KarmaStat username="ana" />
    </QueryClientProvider>,
  )
}

describe('KarmaStat', () => {
  it('shows the total with the post/comment split on hover and for screen readers', () => {
    const html = render({ username: 'ana', postKarma: 7, commentKarma: 5, karma: 12 })
    expect(html).toContain('12 karma')
    expect(html).toContain('title="7 from posts, 5 from comments"')
    expect(html).toContain('(7 from posts, 5 from comments)')
  })

  it('shortens large numbers and keeps negative karma as is', () => {
    expect(render({ username: 'ana', postKarma: 1200, commentKarma: 34, karma: 1234 })).toContain('1.2K karma')
    expect(render({ username: 'ana', postKarma: -8, commentKarma: -2, karma: -10 })).toContain('-10 karma')
  })

  it('shows a placeholder while loading', () => {
    expect(render()).toContain('animate-pulse')
  })

  it('renders nothing when the request fails, so the profile still works', () => {
    expect(render(undefined, true)).toBe('')
  })
})
