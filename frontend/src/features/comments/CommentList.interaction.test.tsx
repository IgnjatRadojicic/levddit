// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/shared/api/errors'
import { queryKeys } from '@/shared/api/queryKeys'
import { createComment, listComments, removeComment } from '@/shared/api/posts'
import { CommentList } from './CommentList'

vi.mock('@/shared/api/posts', () => ({
  createComment: vi.fn(), removeComment: vi.fn(), listComments: vi.fn(),
}))

const comment = { id: 1, postId: 2, authorId: 5, authorUsername: 'marko', content: 'Hello', score: 0, createdAt: '2026-11-25T09:00:00Z' }
const page = { content: [comment], page: 0, size: 20, totalElements: 1, totalPages: 1 }
let container: HTMLDivElement
let root: Root
let client: QueryClient

function Location() { const location = useLocation(); return <output>{location.search}</output> }
function render(user: object | null, location = '/posts/2') {
  client.setQueryData(queryKeys.me, user)
  act(() => root.render(<QueryClientProvider client={client}><MemoryRouter initialEntries={[location]}>
    <CommentList postId={2} postAuthorId={5} commentCount={1} /><Location />
  </MemoryRouter></QueryClientProvider>))
}
function click(button: HTMLButtonElement) { act(() => button.click()) }
function button(text: string) { return [...container.querySelectorAll('button')].find(item => item.textContent === text)! }
function type(value: string) {
  const input = container.querySelector('textarea')!
  act(() => {
    Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')!.set!.call(input, value)
    input.dispatchEvent(new Event('input', { bubbles: true }))
  })
}

beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true)
  HTMLElement.prototype.scrollIntoView = vi.fn()
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
  client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } })
  client.setQueryData(queryKeys.posts.comments(2, 0), page)
  vi.mocked(listComments).mockResolvedValue(page)
})
afterEach(() => {
  act(() => root.unmount())
  container.remove()
  client.clear()
  vi.resetAllMocks()
  vi.unstubAllGlobals()
})

describe('comment actions', () => {
  it('asks visitors to log in and shows remove only to the author or an admin', () => {
    render(null)
    expect(container.textContent).toContain('Log in to comment')
    expect(button('Remove')).toBeUndefined()
    render({ id: 6, username: 'ana', roles: ['USER'] })
    expect(button('Remove')).toBeUndefined()
    render({ id: 5, username: 'marko', roles: ['USER'] })
    expect(button('Remove')).toBeDefined()
    render({ id: 6, username: 'admin', roles: ['ADMIN'] })
    expect(button('Remove')).toBeDefined()
  })

  it('validates, preserves failed text, then refreshes and returns to the first page on success', async () => {
    const secondPage = { ...page, page: 1, totalElements: 21, totalPages: 2 }
    client.setQueryData(queryKeys.posts.comments(2, 1), secondPage)
    vi.mocked(listComments).mockResolvedValue(secondPage)
    vi.mocked(createComment).mockRejectedValueOnce(new ApiError({ status: 403, errorType: 'NOT_COMMUNITY_MEMBER' })).mockResolvedValueOnce(comment)
    render({ id: 5, username: 'marko', roles: ['USER'] }, '/posts/2?page=1')
    click(button('Comment'))
    expect(container.textContent).toContain('Write a comment first')
    type('A new comment')
    await act(async () => { click(button('Comment')); await vi.waitFor(() => expect(createComment).toHaveBeenCalledTimes(1)) })
    expect(container.textContent).toContain('Join the community before commenting')
    expect(container.querySelector('textarea')!.value).toBe('A new comment')
    const invalidate = vi.spyOn(client, 'invalidateQueries')
    await act(async () => { click(button('Comment')); await vi.waitFor(() => expect(createComment).toHaveBeenCalledTimes(2)) })
    await vi.waitFor(() => expect(container.querySelector('output')!.textContent).toBe(''))
    expect(createComment).toHaveBeenLastCalledWith(2, { content: 'A new comment' })
    expect(container.querySelector('textarea')!.value).toBe('')
    expect(invalidate).toHaveBeenCalledWith({ queryKey: queryKeys.posts.all })
  })

  it('confirms removal, reports failure, and refreshes on retry', async () => {
    vi.mocked(removeComment).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(undefined)
    render({ id: 5, username: 'marko', roles: ['USER'] })
    click(button('Remove'))
    const invalidate = vi.spyOn(client, 'invalidateQueries')
    await act(async () => { click(button('Remove comment')); await vi.waitFor(() => expect(removeComment).toHaveBeenCalledTimes(1)) })
    expect(container.textContent).toContain("Couldn't remove the comment")
    await act(async () => { click(button('Remove comment')); await vi.waitFor(() => expect(removeComment).toHaveBeenCalledTimes(2)) })
    expect(removeComment).toHaveBeenCalledWith(1)
    expect(invalidate).toHaveBeenCalledWith({ queryKey: queryKeys.posts.all })
  })

  it('prevents duplicate submissions while the request is pending', async () => {
    let finish!: (value: typeof comment) => void
    vi.mocked(createComment).mockReturnValue(new Promise(resolve => { finish = resolve }))
    render({ id: 5, username: 'marko', roles: ['USER'] })
    type('Hello again')
    await act(async () => { click(button('Comment')) })
    expect(button('Posting…').disabled).toBe(true)
    expect(container.querySelector('textarea')!.disabled).toBe(true)
    await act(async () => { finish(comment) })
    expect(createComment).toHaveBeenCalledTimes(1)
  })
})
