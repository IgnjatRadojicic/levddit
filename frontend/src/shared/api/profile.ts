import type { KarmaResponse, ProfileOverviewResponse } from './contracts/profile'
import type { UserProfileResponse } from './contracts/users'
import { http } from './http'

/** A public profile excludes the account's email and other private details. */
export interface PublicUserProfile {
  username: string
  firstName: string
  lastName: string
  createdAt: string
}

export function getPublicUserProfile(username: string): Promise<PublicUserProfile> {
  return http<PublicUserProfile>(`/api/users/public/${encodeURIComponent(username)}`)
}

/** Look up a username by its stable user ID; deleted or missing users return 404. */
export function getPublicUserProfileById(id: number): Promise<{ username: string }> {
  return http<{ username: string }>(`/api/users/public/id/${id}`)
}

/** Karma from post-service. An unknown username gets 0, not 404: post-service doesn't know which users exist. */
export function getUserKarma(username: string): Promise<KarmaResponse> {
  return http<KarmaResponse>(`/api/karma/${encodeURIComponent(username)}`)
}

/*
  Real requests only: no mock store and no seeded people or posts.

  There is no profile overview endpoint yet, so the identity comes from GET /api/users/me and the posts are
  fetched separately with listPosts({ authorId }) (see features/profile/useMyPosts).
*/

/** The real account, narrowed to what the profile shows. */
export function getMyProfileOverview(): Promise<ProfileOverviewResponse> {
  return http<UserProfileResponse>('/api/users/me').then(me => ({
    id: me.id,
    username: me.username,
    firstName: me.firstName,
    lastName: me.lastName,
  }))
}

/** `PATCH /api/users/me`: the real auth-service endpoint. First and last name only; the username never changes. */
export function updateMyName(firstName: string, lastName: string): Promise<UserProfileResponse> {
  return http<UserProfileResponse>('/api/users/me', {
    method: 'PATCH',
    body: { firstName, lastName },
  })
}
