import type { PageParams, PageResponse } from './contracts/common'
import {
  type CommunityDetailResponse,
  type CommunityListParams,
  type CommunityMembershipResponse,
  type CommunityResponse,
  type UpdateCommunityRequest,
} from './contracts/communities'
import { http } from './http'
/* community-service, /api/communities/**. All operations use the real API. */

/**
 * `GET /api/communities?sort=&name=&inactive=&page=&size=`: active communities, newest first by
 * default. The backend's admin handler is selected by the presence of `inactive`, so the parameter
 * is left out entirely for the public list (`inactive=false` would still require ADMIN).
 */
export function listCommunities({
  sort = 'new',
  name,
  inactive,
  page,
  size,
}: CommunityListParams = {}): Promise<PageResponse<CommunityResponse>> {
  return http<PageResponse<CommunityResponse>>('/api/communities', {
    query: {
      sort,
      name,
      inactive: inactive === true ? true : undefined,
      page,
      size,
    },
  })
}

/** The path of one community. Names are plain (`COMMUNITY_NAME_PATTERN`); encoded anyway, so a typed URL can't escape it. */
const communityPath = (name: string) => `/api/communities/${encodeURIComponent(name)}`

/** `GET /api/communities/{name}`: found in any case; 404 if it does not exist or is shut down. */
export function getCommunity(name: string): Promise<CommunityDetailResponse> {
  return http<CommunityDetailResponse>(communityPath(name))
}

/** `PUT /api/communities/{name}/members/me`: join; 204. Joining twice is harmless. */
export function joinCommunity(name: string): Promise<void> {
  return http<void>(`${communityPath(name)}/members/me`, { method: 'PUT' })
}

/** `DELETE /api/communities/{name}/members/me`: leave. Leaving when not a member is harmless. */
export function leaveCommunity(name: string): Promise<void> {
  return http<void>(`${communityPath(name)}/members/me`, { method: 'DELETE' })
}

/** `GET /api/communities/{name}/members/me`: whether the caller has joined; 401 when logged out. */
export function getCommunityMembership(name: string): Promise<CommunityMembershipResponse> {
  return http<CommunityMembershipResponse>(`${communityPath(name)}/members/me`)
}

/** `GET /api/communities/members/me`: the caller's joined communities, newest join first; 401 when logged out. */
export function listMyCommunities(params: PageParams = {}): Promise<PageResponse<CommunityResponse>> {
  return http<PageResponse<CommunityResponse>>('/api/communities/members/me', {
    query: { page: params.page, size: params.size },
  })
}

/** `PATCH /api/communities/{name}` (ADMIN): the description only; the name never changes. */
export function updateCommunityDescription(name: string, request: UpdateCommunityRequest): Promise<void> {
  return http<void>(communityPath(name), { method: 'PATCH', body: request })
}

/** `DELETE /api/communities/{name}` (ADMIN): permanent shut-down; its posts are removed too. */
export function deactivateCommunity(name: string): Promise<void> {
  return http<void>(communityPath(name), { method: 'DELETE' })
}
