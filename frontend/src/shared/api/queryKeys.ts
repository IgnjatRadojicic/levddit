import type { AdminCommunityFilters, AdminUserFilters } from './admin'
import type { PageParams } from './contracts/common'
import type { CommunityListParams } from './contracts/communities'
import type { FollowingPostParams, PostListParams, TopPeriod } from './contracts/posts'
import type { NotificationListParams } from './contracts/notifications'

/**
 * Every TanStack Query key in one place. A key names a piece of server data, and the cache stores one
 * answer per key; keys are arrays so a prefix covers a whole family (`queryKeys.communities.all`
 * matches every community query when they all need loading again).
 */
export const queryKeys = {
  /** Who is logged in. */
  me: ['me'] as const,
  admin: {
    users: ['admin', 'users'] as const,
    userList: (filters: AdminUserFilters) => ['admin', 'users', filters] as const,
    posts: ['admin', 'posts'] as const,
    postList: (q: string, page: number) => ['admin', 'posts', { q, page }] as const,
    comments: (postId: number, page: number) => ['admin', 'comments', postId, page] as const,
    community: (name: string | undefined) => ['admin', 'community', name?.toLowerCase()] as const,
  },
  /** The logged-in user's profile Overview (communities and recent posts). */
  profile: {
    overview: ['profile', 'overview'] as const,
    publicById: (id: number) => ['profile', 'publicById', id] as const,
    public: (username: string) => ['profile', 'public', username.toLowerCase()] as const,
    /** Usernames are unique ignoring case, so u/Ana and u/ana share one karma entry. */
    karma: (username: string) => ['profile', 'karma', username.toLowerCase()] as const,
  },
  communities: {
    all: ['communities'] as const,
    adminList: (filters: AdminCommunityFilters) => ['communities', 'admin', filters] as const,
    /** The caller's own membership: one per viewer, never shared between accounts. */
    membership: (name: string, userId: number) => ['communities', 'membership', name.toLowerCase(), userId] as const,
    /** Prefix for every page of the caller's joined communities; invalidated on join/leave. */
    mine: ['communities', 'mine'] as const,
    mineList: (params: PageParams) => ['communities', 'mine', params] as const,
    search: (name: string, limit: number) => ['communities', 'search', name, limit] as const,
    /** Every directory page/filter; invalidating this prefix also refreshes views that are off-screen. */
    lists: ['communities', 'list'] as const,
    /** The search page: every filter is part of the key, so results never get mixed up. */
    list: (filters: CommunityListParams) => ['communities', 'list', filters] as const,
    /** Names are unique ignoring case, so `Frontend` and `frontend` share one entry. */
    detail: (name: string) => ['communities', 'detail', name.toLowerCase()] as const,
    /** ADMIN: a shut-down community found through the admin list (there is no inactive detail endpoint). */
    inactive: (name: string) => ['communities', 'inactive', name.toLowerCase()] as const,
  },
  posts: {
    all: ['posts'] as const,
    /** One feed page: the community, search and page are all part of the key. */
    list: (params: PostListParams) => ['posts', 'list', params] as const,
    /** The top 10: one answer per period. */
    top: (period: TopPeriod) => ['posts', 'top', period] as const,
    /** Prefix for every page of the following feed; invalidated on join/leave. */
    followingPages: ['posts', 'following'] as const,
    /** One page of the following feed: the sort and page are part of the key. */
    following: (params: FollowingPostParams) => ['posts', 'following', params] as const,
    /** The top bar's title suggestions: fewer than a page, keyed by the typed text. */
    search: (q: string, limit: number) => ['posts', 'search', q, limit] as const,
    /** The profile's short list of the logged-in user's posts. */
    byAuthor: (authorId: number, limit: number) => ['posts', 'byAuthor', authorId, limit] as const,
    detail: (id: number) => ['posts', 'detail', id] as const,
    /** One page of a post's comments, under the post so removing the post can clear both. */
    comments: (postId: number, page: number) => ['posts', 'detail', postId, 'comments', page] as const,
    commentPages: (postId: number) => ['posts', 'detail', postId, 'comments'] as const,
    commentVotes: (postId: number) => ['comment-vote', postId] as const,
  },
  notifications: {
    all: ['notifications'] as const,
    lists: (userId: number | null) => ['notifications', 'list', userId] as const,
    list: (userId: number | null, params: NotificationListParams) => ['notifications', 'list', userId, params] as const,
    unreadCount: (userId: number | null) => ['notifications', 'unread-count', userId] as const,
    preferences: (userId: number | null) => ['notifications', 'preferences', userId] as const,
  },
}
