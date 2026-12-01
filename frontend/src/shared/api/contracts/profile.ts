/*
  There is no profile overview endpoint yet: identity comes from the real GET /api/users/me and the user's
  posts from the real GET /api/posts?authorId=. Keeping them as two requests lets the posts fail on their own.
*/

/** `GET /api/users/me`, narrowed to the fields the profile shows. The id is the post author id (the token's sub). */
export interface ProfileOverviewResponse {
  id: number
  username: string
  firstName: string
  lastName: string
}

/** `GET /api/karma/{username}`: summed scores of the user's posts and comments that are not removed. */
export interface KarmaResponse {
  username: string
  postKarma: number
  commentKarma: number
  karma: number
}
