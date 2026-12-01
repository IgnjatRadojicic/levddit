// @vitest-environment jsdom
import { act } from 'react'
import { createRoot, type Root } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/shared/api/errors'
import { getMe } from '@/shared/api/auth'
import type { MeResponse } from '@/shared/api/contracts/auth'
import type { PageResponse } from '@/shared/api/contracts/common'
import type { CommentResponse } from '@/shared/api/contracts/posts'
import { queryKeys } from '@/shared/api/queryKeys'
import { createComment, listComments, removeComment, unvoteComment, voteComment } from '@/shared/api/posts'
import { CommentList } from './CommentList'

vi.mock('@/shared/api/posts', () => ({
  createComment: vi.fn(), removeComment: vi.fn(), listComments: vi.fn(), voteComment: vi.fn(), unvoteComment: vi.fn(),
}))
vi.mock('@/shared/api/auth', () => ({ getMe: vi.fn() }))

const comment = { id: 1, postId: 2, authorId: 5, authorUsername: 'marko', content: 'Hello', score: 0, myVote: null, createdAt: '2026-11-25T09:00:00Z' }
const page: PageResponse<CommentResponse> = { content: [comment], page: 0, size: 20, totalElements: 1, totalPages: 1 }
let container: HTMLDivElement
let root: Root
let client: QueryClient

function Location() { const location = useLocation(); return <output>{location.search}</output> }
function render(user: object | null | undefined, location = '/posts/2') {
  if (user !== undefined) client.setQueryData(queryKeys.me, user)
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

  it('disables self-votes, including for admins, and offers visitors login links', () => {
    render(null)
    expect(container.querySelector('a[aria-label="Log in to upvote"]')).not.toBeNull()
    render({ id: 5, username: 'marko', roles: ['ADMIN'] })
    expect((container.querySelector('button[aria-label="Upvote"]') as HTMLButtonElement).disabled).toBe(true)
    expect((container.querySelector('button[aria-label="Downvote"]') as HTMLButtonElement).disabled).toBe(true)
  })

  it('keeps arrows disabled while the current user loads, then enables them for a voter', async () => {
    let finish!: (user: MeResponse) => void
    vi.mocked(getMe).mockReturnValue(new Promise(resolve => { finish = resolve }))
    render(undefined)
    expect(container.querySelector('a[aria-label="Log in to upvote"]')).toBeNull()
    expect((container.querySelector('button[aria-label="Upvote"]') as HTMLButtonElement).disabled).toBe(true)
    expect((container.querySelector('button[aria-label="Downvote"]') as HTMLButtonElement).disabled).toBe(true)
    await act(async () => { finish({ id: 6, username: 'ana', roles: ['USER'] }) })
    await vi.waitFor(() => expect((container.querySelector('button[aria-label="Upvote"]') as HTMLButtonElement).disabled).toBe(false))
  })

  it('keeps the optimistic vote and lock through remount, then reconciles and supports switching and removing', async () => {
    let finish!: () => void
    vi.mocked(voteComment).mockReturnValueOnce(new Promise(resolve => { finish = resolve })).mockResolvedValue(undefined)
    vi.mocked(unvoteComment).mockResolvedValue(undefined)
    const voted = { ...comment, score: 1, myVote: 1 as const }
    const downvoted = { ...comment, score: -1, myVote: -1 as const }
    render({ id: 6, username: 'ana', roles: ['USER'] })
    const arrow = (name: string) => container.querySelector(`button[aria-label="${name}"]`) as HTMLButtonElement
    await act(async () => { click(arrow('Upvote')) })
    await vi.waitFor(() => expect(arrow('Upvote').getAttribute('aria-pressed')).toBe('true'))
    expect(arrow('Upvote').disabled).toBe(true)
    expect(container.querySelector('[aria-label="1 points"]')).not.toBeNull()
    await act(async () => { await client.invalidateQueries({ queryKey: queryKeys.posts.comments(2, 0) }) })
    expect(listComments).not.toHaveBeenCalled()
    act(() => root.render(null))
    render({ id: 6, username: 'ana', roles: ['USER'] })
    expect(arrow('Upvote').getAttribute('aria-pressed')).toBe('true')
    expect(arrow('Downvote').disabled).toBe(true)
    vi.mocked(listComments).mockResolvedValue({ ...page, content: [voted] })
    await act(async () => { finish() })
    await vi.waitFor(() => expect(arrow('Downvote').disabled).toBe(false))
    expect(voteComment).toHaveBeenCalledWith(1, 1)

    vi.mocked(listComments).mockResolvedValue({ ...page, content: [downvoted] })
    await act(async () => { click(arrow('Downvote')) })
    await vi.waitFor(() => expect(arrow('Downvote').getAttribute('aria-pressed')).toBe('true'))
    await vi.waitFor(() => expect(arrow('Downvote').disabled).toBe(false))
    expect(voteComment).toHaveBeenLastCalledWith(1, -1)
    expect(container.querySelector('[aria-label="-1 points"]')).not.toBeNull()

    vi.mocked(listComments).mockResolvedValue(page)
    await act(async () => { click(arrow('Downvote')) })
    await vi.waitFor(() => expect(unvoteComment).toHaveBeenCalledWith(1))
    await vi.waitFor(() => expect(arrow('Downvote').getAttribute('aria-pressed')).toBe('false'))
  })

  it('rolls back a failed vote and allows a retry', async () => {
    vi.mocked(voteComment).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(undefined)
    render({ id: 6, username: 'ana', roles: ['USER'] })
    const arrow = () => container.querySelector('button[aria-label="Upvote"]') as HTMLButtonElement
    await act(async () => { click(arrow()) })
    await vi.waitFor(() => expect(container.textContent).toContain("Couldn't vote, try again"))
    expect(arrow().getAttribute('aria-pressed')).toBe('false')
    expect(container.querySelector('[aria-label="0 points"]')).not.toBeNull()
    await vi.waitFor(() => expect(arrow().disabled).toBe(false))
    vi.mocked(listComments).mockResolvedValue({ ...page, content: [{ ...comment, score: 1, myVote: 1 }] })
    await act(async () => { click(arrow()) })
    await vi.waitFor(() => expect(voteComment).toHaveBeenCalledTimes(2))
  })

  it('allows votes during a background refresh and cancels the stale response', async () => {
    let refresh!: (value: typeof page) => void
    let finish!: () => void
    vi.mocked(voteComment).mockReturnValue(new Promise(resolve => { finish = resolve }))
    vi.mocked(listComments).mockReturnValueOnce(new Promise(resolve => { refresh = resolve }))
    render({ id: 6, username: 'ana', roles: ['USER'] })
    const arrow = () => container.querySelector('button[aria-label="Downvote"]') as HTMLButtonElement
    act(() => { void client.invalidateQueries({ queryKey: queryKeys.posts.comments(2, 0) }) })
    await vi.waitFor(() => expect(listComments).toHaveBeenCalledTimes(1))
    expect(arrow().disabled).toBe(false)
    await act(async () => { click(arrow()) })
    await vi.waitFor(() => expect(voteComment).toHaveBeenCalledWith(1, -1))
    // The API call can start before Query's batched notifications reach the DOM.
    await vi.waitFor(() => {
      expect(arrow().disabled).toBe(true)
      expect(arrow().getAttribute('aria-pressed')).toBe('true')
    })
    await act(async () => { refresh(page) })
    expect(arrow().getAttribute('aria-pressed')).toBe('true')
    vi.mocked(listComments).mockResolvedValue({ ...page, content: [{ ...comment, score: -1, myVote: -1 }] })
    await act(async () => { finish() })
    await vi.waitFor(() => expect(arrow().disabled).toBe(false))
    expect(arrow().getAttribute('aria-pressed')).toBe('true')
  })

  it('votes on two comments concurrently, rolling back only the failed vote and refetching after both settle', async () => {
    let failFirst!: (reason: Error) => void
    let finishSecond!: () => void
    const second = { ...comment, id: 2, authorId: 7, authorUsername: 'jane' }
    const both = { ...page, content: [comment, second], totalElements: 2 }
    client.setQueryData(queryKeys.posts.comments(2, 0), both)
    vi.mocked(voteComment).mockImplementation(id => id === 1
      ? new Promise((_resolve, reject) => { failFirst = reject })
      : new Promise(resolve => { finishSecond = resolve }))
    render({ id: 6, username: 'ana', roles: ['USER'] })
    const up = (name: string) => container.querySelector(`article[aria-label="Comment by ${name}"] button[aria-label="Upvote"]`) as HTMLButtonElement
    await act(async () => { click(up('marko')) })
    await vi.waitFor(() => expect(voteComment).toHaveBeenCalledWith(1, 1))
    await vi.waitFor(() => expect(up('marko').disabled).toBe(true))
    expect(up('jane').disabled).toBe(false)
    await act(async () => { click(up('jane')) })
    await vi.waitFor(() => expect(voteComment).toHaveBeenCalledWith(2, 1))
    await act(async () => { failFirst(new Error('offline')) })
    await vi.waitFor(() => expect(up('marko').getAttribute('aria-pressed')).toBe('false'))
    expect(up('jane').getAttribute('aria-pressed')).toBe('true')
    expect(up('jane').disabled).toBe(true)
    expect(listComments).not.toHaveBeenCalled()
    vi.mocked(listComments).mockResolvedValue({ ...both, content: [comment, { ...second, score: 1, myVote: 1 }] })
    await act(async () => { finishSecond() })
    await vi.waitFor(() => expect(listComments).toHaveBeenCalledTimes(1))
    expect(up('marko').getAttribute('aria-pressed')).toBe('false')
    expect(up('jane').getAttribute('aria-pressed')).toBe('true')
  })
})
