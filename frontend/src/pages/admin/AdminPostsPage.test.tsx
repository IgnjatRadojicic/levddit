// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { adminApi } from '@/shared/api/admin'
import type { PostResponse } from '@/shared/api/contracts/posts'
import { queryKeys } from '@/shared/api/queryKeys'
import { AdminPostsPage } from './AdminPostsPage'

const post: PostResponse = {
  id: 7, title: 'Post title', content: 'Post preview', authorId: 2, authorUsername: 'ana',
  communityId: 3, communityName: 'backend', score: 12, commentCount: 1,
  createdAt: '2026-11-25T09:00:00Z', updatedAt: null, images: [{ id: 1, url: '/image-1' }],
}
let container: HTMLDivElement
let root: Root
let client: QueryClient

function Location() { const location = useLocation(); return <output>{location.pathname}</output> }
function render(images = post.images) {
  client.setQueryData(queryKeys.admin.postList('', 0), { content: [{ ...post, images }], page: 0, size: 10, totalElements: 1, totalPages: 1 })
  act(() => root.render(<QueryClientProvider client={client}><MemoryRouter initialEntries={['/admin/posts']}><AdminPostsPage /><Location /></MemoryRouter></QueryClientProvider>))
}
function click(element: Element, options: MouseEventInit = {}, type = 'click') {
  act(() => { element.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, ...options })) })
}
function button(text: string) { return [...document.querySelectorAll('button')].find(item => item.textContent === text)! }
function labelled(label: string) { return document.querySelector(`[aria-label="${label}"]`)! }
function location() { return container.querySelector('output')!.textContent }

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  vi.stubGlobal('matchMedia', vi.fn(() => ({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() })))
  HTMLDialogElement.prototype.showModal = function (this: HTMLDialogElement) { this.setAttribute('open', '') }
  HTMLDialogElement.prototype.close = function (this: HTMLDialogElement) { this.removeAttribute('open') }
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } })
  client.setQueryData(queryKeys.me, { id: 5, username: 'admin', roles: ['ADMIN'] })
})
afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  window.getSelection()?.removeAllRanges()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('admin post cards', () => {
  it('uses the feed card for navigation and retains accessible links', () => {
    render()
    expect(container.querySelector('h2 a')?.getAttribute('href')).toBe('/posts/7')
    expect([...container.querySelectorAll('a')].find(a => a.textContent?.includes('1 comment'))?.getAttribute('href')).toBe('/posts/7#comments')
    expect([...container.querySelectorAll('a')].find(a => a.textContent === 'Moderate author')?.getAttribute('href')).toBe('/admin-app/users?username=ana')
    click(container.querySelector('article p')!)
    expect(location()).toBe('/posts/7')
  })

  it('opens the image without navigating, and keeps carousel controls on the page', () => {
    render([{ id: 1, url: '/image-1' }, { id: 2, url: '/image-2' }])
    expect(labelled('Post images')).not.toBeNull()
    const strip = labelled('Image 1 of 2. Use the arrow keys to move.') as HTMLElement
    strip.scrollTo = vi.fn()
    click(labelled('Next image'))
    expect(strip.scrollTo).toHaveBeenCalled()
    click(labelled('Enlarge image 1'))
    expect(document.querySelector('dialog[open] img')?.getAttribute('src')).toBe('/image-1')
    expect(location()).toBe('/admin/posts')
    click(labelled('Close image'))
    expect(location()).toBe('/admin/posts')
  })

  it('confirms moderation removal without navigating', async () => {
    vi.spyOn(adminApi, 'removePost').mockResolvedValue(undefined)
    render()
    click(button('Remove post'))
    expect(location()).toBe('/admin/posts')
    expect(document.querySelector('dialog[open]')?.textContent).toContain('Remove this post?')
    const confirm = [...document.querySelectorAll('dialog button')].find(item => item.textContent === 'Remove post')!
    await act(async () => { click(confirm); await vi.waitFor(() => expect(adminApi.removePost).toHaveBeenCalledWith(7)) })
    expect(location()).toBe('/admin/posts')
  })
})
