import type { Instant, PageParams } from './common'

/* community-service, /api/communities/**. A community's name is its id in URLs: stored without the
   "l/" prefix (the UI adds it), never changes, and matches [A-Za-z0-9_-]{1,50}. */

export const COMMUNITY_NAME_PATTERN = /^[A-Za-z0-9_-]{1,50}$/

/** One community in a list: `CommunityDTO.java`. Deliberately small; the detail has the rest. */
export interface CommunityResponse {
  name: string
  memberCount: number
  /** Whether the caller has joined; always false without a session. */
  joined: boolean
}

/** `GET /api/communities/{name}`: `CommunityDetailDTO.java`. Its `id` is what lists and creates posts. */
export interface CommunityDetailResponse {
  id: number
  creatorId: number
  name: string
  description: string | null
  memberCount: number
  createdAt: Instant
  /** Whether the caller has joined; always false without a session. */
  joined: boolean
}

/** `GET /api/communities/{name}/members/me`: whether the caller has joined. Requires a session. */
export interface CommunityMembershipResponse {
  joined: boolean
}

/** `GET /api/communities/members/me?page=&size=` returns a `PageResponse<CommunityResponse>` of the
 * caller's joined communities, most recently joined first. Requires a session. */

/** `new`: newest first. `top`: most members. `hot` is not supported by the backend. */
export type CommunitySort = 'new' | 'top'

/** `GET /api/communities?sort=&name=&inactive=&page=&size=` */
export interface CommunityListParams extends PageParams {
  sort?: CommunitySort
  /** Filters by name (contains, any case; at most 50 characters). */
  name?: string
  /**
   * ADMIN only: list shut-down communities instead of active ones. The real backend selects its admin
   * handler by the *presence* of this parameter, so it must be omitted entirely when off.
   */
  inactive?: boolean

}

/** `POST /api/communities` (ADMIN): `CreateCommunityRequest.java`. */
export interface CreateCommunityRequest {
  name: string
  /** Up to 2000 characters; may be empty. */
  description?: string | null
}

/** `PATCH /api/communities/{name}` (ADMIN): `UpdateCommunityRequest.java`. Only the description changes. */
export interface UpdateCommunityRequest {
  description: string
}
