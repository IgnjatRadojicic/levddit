// @vitest-environment jsdom
import { act } from 'react'
import { createRoot } from 'react-dom/client'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { PageMetadata } from './PageMetadata'
import { Seo } from '@/app/Seo'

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

function Page() {
  const { pathname } = useLocation()
  return <>
    <Seo />
    {pathname === '/posts/1' && <PageMetadata title={'A <script> & "quoted" post'} description={'A <b>plain text</b> body & discussion.'} type="article" />}
    {pathname === '/posts/2' && <PageMetadata title="Post" description="Read posts and join discussions on Levddit." type="article" />}
    {pathname === '/communities' && <PageMetadata title="Discover communities" description="Explore public communities." />}
  </>
}

it('replaces all metadata on navigation, escapes text, and retains indexing directives', async () => {
  const router = createMemoryRouter([{ path: '*', element: <Page /> }], { initialEntries: ['/posts/1?utm_source=mail#comments'] })
  await act(async () => root.render(<RouterProvider router={router} />))
  const meta = (key: string) => document.head.querySelector(`meta[property="${key}"]`)?.getAttribute('content')
  const canonical = () => document.head.querySelector('link[rel="canonical"]')?.getAttribute('href')
  expect(document.title).toBe('A <script> & "quoted" post | Levddit')
  expect(document.head.querySelector('script')).toBeNull()
  expect(meta('og:description')).toBe('A <b>plain text</b> body & discussion.')
  expect(meta('og:image')).toBe('http://localhost:3000/brand/levi9-mark.png')
  expect(meta('og:image:alt')).toBeTruthy()
  expect(meta('og:site_name')).toBe('Levddit')
  expect(meta('og:type')).toBe('article')
  expect(canonical()).toBe('http://localhost:3000/posts/1')
  await act(async () => { await router.navigate('/posts/2') })
  expect(document.title).toBe('Post | Levddit')
  expect(document.head.textContent).not.toContain('quoted')
  expect(meta('og:description')).not.toContain('plain text')
  await act(async () => { await router.navigate('/communities?postsPage=2&utm_medium=email') })
  expect(meta('og:type')).toBe('website')
  expect(meta('og:url')).toBe(canonical())
  expect(canonical()).toBe('http://localhost:3000/communities?postsPage=2')
  await act(async () => { await router.navigate('/signin') })
  expect(document.title).toBe('Levddit')
  expect(document.head.querySelector('meta[name="robots"]')?.getAttribute('content')).toContain('noindex')
  expect(document.head.querySelectorAll('title')).toHaveLength(1)
  expect(document.head.querySelectorAll('meta[name="description"]')).toHaveLength(1)
  expect(document.head.querySelectorAll('link[rel="canonical"]')).toHaveLength(1)
  for (const key of ['og:title', 'og:description', 'og:url', 'og:type', 'og:site_name', 'og:image', 'og:image:alt']) {
    expect(document.head.querySelectorAll(`meta[property="${key}"]`)).toHaveLength(1)
  }
})
