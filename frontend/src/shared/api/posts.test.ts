import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from './errors'
import { resetMockDb } from './mock/db'
import { setMockLatency } from './mock/server'
import {
  createComment,
  createPost,
  getPost,
  getTopPosts,
  listComments,
  listFollowingPosts,
  listPosts,
  removeComment,
  removePost,
  unvoteComment,
  unvotePost,
  updatePost,
  voteComment,
  votePost,
} from './posts'

/** The status of the ApiError a call rejects with. */
async function statusOf(call: Promise<unknown>): Promise<number> {
  const error = await call.then(() => undefined, (e: unknown) => e)
  expect(error).toBeInstanceOf(ApiError)
  return (error as ApiError).status
}

beforeEach(() => {
  setMockLatency(0)
  resetMockDb()
})

describe('post reads (real API)', () => {
  const fetchMock = vi.fn<typeof fetch>()
  const examplePage = { content: [], page: 1, size: 5, totalElements: 6, totalPages: 2 }

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
    fetchMock.mockImplementation(async () =>
      new Response(JSON.stringify(examplePage), { status: 200, headers: { 'Content-Type': 'application/json' } }))
  })

  afterEach(() => {
    fetchMock.mockReset()
    vi.unstubAllGlobals()
  })

  it('asks for the main page with no filters, and returns the page as the backend gives it', async () => {
    expect(await listPosts()).toEqual(examplePage)
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts')
  })

  it('sends the community, search and page it is given', async () => {
    await listPosts({ communityId: 3, q: 'tailwind', page: 1, size: 5 })
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts?communityId=3&q=tailwind&page=1&size=5')
  })

  it('asks for the top posts, defaulting to all time', async () => {
    const top = [{ id: 7, title: 'React tips', score: 9 }]
    fetchMock.mockImplementationOnce(async () =>
      new Response(JSON.stringify(top), { status: 200, headers: { 'Content-Type': 'application/json' } }))
    expect(await getTopPosts()).toEqual(top)
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/top?period=ALL')
  })

  it('sends the WEEK period when asked for this week', async () => {
    fetchMock.mockImplementationOnce(async () =>
      new Response('[]', { status: 200, headers: { 'Content-Type': 'application/json' } }))
    expect(await getTopPosts('WEEK')).toEqual([])
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/top?period=WEEK')
  })

  it('asks for the following feed with its sort and page', async () => {
    expect(await listFollowingPosts({ sort: 'top', page: 2, size: 10 })).toEqual(examplePage)
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/following?sort=top&page=2&size=10')
  })

  it('asks for one post by id', async () => {
    await getPost(42)
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/42')
  })

  it('turns a 404 for a missing or removed post into an ApiError', async () => {
    fetchMock.mockImplementation(async () => new Response(JSON.stringify({ status: 404, title: 'Not Found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/problem+json' },
    }))
    expect(await statusOf(getPost(18))).toBe(404)
  })

  it('edits a post with a PATCH of both fields, with the CSRF header', async () => {
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
    await updatePost(42, { title: 'New title', content: null })
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/posts/42')
    expect(init).toMatchObject({ method: 'PATCH', body: JSON.stringify({ title: 'New title', content: null }) })
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })

  it('creates a post as multipart: a JSON part named post, then each image', async () => {
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
    const image = new File(['png'], 'map.png', { type: 'image/png' })
    await createPost({ title: 'New one', content: null, communityId: 3 }, [image, image])
    const [url, init] = fetchMock.mock.calls[0]!
    expect([url, init?.method]).toEqual(['/api/posts', 'POST'])
    const form = init?.body as FormData
    const post = form.get('post') as Blob
    expect(post.type).toBe('application/json')
    expect(JSON.parse(await post.text())).toEqual({ title: 'New one', content: null, communityId: 3 })
    expect(form.getAll('images')).toHaveLength(2)
    // The browser sets the multipart boundary itself, so no Content-Type is sent by hand.
    expect(new Headers(init?.headers).has('Content-Type')).toBe(false)
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })

  it('removes a post with a DELETE and takes the 204 as done', async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }))
    await expect(removePost(42)).resolves.toBeUndefined()
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/42')
    expect(fetchMock.mock.calls[0]?.[1]).toMatchObject({ method: 'DELETE' })
  })

  it('asks for a page of a post\'s comments', async () => {
    await listComments(42, { page: 1, size: 10 })
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/42/comments?page=1&size=10')
  })

  it('creates a comment with JSON and the CSRF token', async () => {
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
    await createComment(42, { content: 'Hello' })
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/posts/42/comments')
    expect(init).toMatchObject({ method: 'POST', body: JSON.stringify({ content: 'Hello' }) })
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })

  it('removes a comment and accepts a 204', async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }))
    await expect(removeComment(7)).resolves.toBeUndefined()
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/comments/7')
    expect(fetchMock.mock.calls[0]?.[1]).toMatchObject({ method: 'DELETE' })
  })

  it('casts and removes comment votes through the gateway with CSRF protection', async () => {
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }))
    await expect(voteComment(7, -1)).resolves.toBeUndefined()
    await expect(unvoteComment(7)).resolves.toBeUndefined()
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/comments/7/vote')
    expect(init).toMatchObject({ method: 'PUT', body: JSON.stringify({ value: -1 }) })
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
    expect(fetchMock.mock.calls[1]?.[0]).toBe('/api/comments/7/vote')
    expect(fetchMock.mock.calls[1]?.[1]).toMatchObject({ method: 'DELETE' })
    expect(new Headers(fetchMock.mock.calls[1]?.[1]?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })
})

describe('votes', () => {
  const fetchMock = vi.fn<typeof fetch>()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    fetchMock.mockReset()
    vi.unstubAllGlobals()
  })

  it.each([1, -1] as const)('puts a %i vote on the post, with the CSRF header', async value => {
    vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=gateway-token' })
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }))
    await expect(votePost(42, value)).resolves.toBeUndefined()
    const [url, init] = fetchMock.mock.calls[0]!
    expect(url).toBe('/api/posts/42/vote')
    expect(init).toMatchObject({ method: 'PUT', body: JSON.stringify({ value }) })
    expect(new Headers(init?.headers).get('X-XSRF-TOKEN')).toBe('gateway-token')
  })

  it('takes a vote back with a bodyless DELETE and accepts the 204', async () => {
    fetchMock.mockImplementation(async () => new Response(null, { status: 204 }))
    await expect(unvotePost(42)).resolves.toBeUndefined()
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/posts/42/vote')
    expect(fetchMock.mock.calls[0]?.[1]).toMatchObject({ method: 'DELETE' })
    expect(fetchMock.mock.calls[0]?.[1]?.body).toBeUndefined()
  })

})
