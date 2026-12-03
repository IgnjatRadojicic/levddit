// @vitest-environment jsdom
import { act } from 'react'
import { createRoot } from 'react-dom/client'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Seo } from './Seo'

describe('route indexing', () => {
  let container: HTMLDivElement
  let root: ReturnType<typeof createRoot>

  beforeEach(() => {
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
    container = document.createElement('div')
    document.body.append(container)
    root = createRoot(container)
  })

  afterEach(() => {
    act(() => root.unmount())
    container.remove()
    vi.unstubAllGlobals()
  })

  it('updates the robots directive as the visitor navigates between routes', async () => {
    const router = createMemoryRouter([{ path: '*', element: <Seo /> }], { initialEntries: ['/signin'] })
    await act(async () => root.render(<RouterProvider router={router} />))

    const directive = () => document.head.querySelector('meta[name="robots"]')?.getAttribute('content')
    expect(directive()).toBe('noindex, follow')
    for (const path of ['/', '/communities', '/l/frontend', '/posts/42', '/u/ana']) {
      await act(async () => { await router.navigate(path) })
      expect(directive(), path).toBeUndefined()
    }
    for (const path of ['/signup', '/admin', '/admin/users', '/admin/communities', '/admin/posts', '/admin/unknown', '/profile', '/notifications', '/l/frontend/submit', '/missing']) {
      await act(async () => { await router.navigate(path) })
      expect(directive(), path).toBe('noindex, follow')
    }
  })
})
