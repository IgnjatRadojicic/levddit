import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { PostFeed } from '@/features/posts/PostFeed'
import { KarmaStat } from '@/features/profile/KarmaStat'
import { UserAvatar } from '@/features/users/UserAvatar'
import { isApiError } from '@/shared/api/errors'
import { getPublicUserProfile } from '@/shared/api/profile'
import { queryKeys } from '@/shared/api/queryKeys'
import { routes } from '@/shared/config/routes'
import { PageMetadata } from '@/shared/seo/PageMetadata'

/**
 * A public identity and the user's posts, available to visitors as well as logged-in users.
 * Both come from the username in the address, so the two requests go out together instead of one after the other.
 */
export function PublicProfilePage() {
  const { username = '' } = useParams()
  const { data, error, isPending, refetch } = useQuery({
    queryKey: queryKeys.profile.public(username),
    queryFn: () => getPublicUserProfile(username),
  })

  if (isApiError(error) && error.status === 404) {
    return (
      <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
        <PageMetadata title="Profile unavailable" description="This profile is unavailable on Levddit." type="profile" />
        <meta name="robots" content="noindex, follow" />
        <h1 className="text-h3">This user is unavailable</h1>
        <Link to={routes.home} className="mt-4 inline-block text-small text-accent underline">Back to Home</Link>
      </div>
    )
  }

  // The stored spelling once the profile is in, the address's until then (u/Ana and u/ana are one user).
  const name = data?.username ?? username
  return (
    <div className="grid gap-4">
      {data && !isPending && !error ? (
        <PageMetadata title={`u/${data.username}`} description={`View u/${data.username}'s public profile and posts on Levddit.`} path={routes.user(data.username)} type="profile" />
      ) : (
        <PageMetadata title="Public profile" description="Explore public profiles and posts on Levddit." type="profile" />
      )}
      {isPending ? (
        <div aria-busy="true" aria-label="Loading profile" className="h-28 animate-pulse rounded-lg bg-surface" />
      ) : error ? (
        <div className="rounded-lg border border-line bg-bg px-card-pad py-10 text-center">
          <h1 className="text-h3">Couldn't load this profile</h1>
          <button type="button" onClick={() => void refetch()} className="mt-4 cursor-pointer text-small text-accent underline">Try again</button>
        </div>
      ) : (
        <header className="flex items-center gap-4 rounded-lg border border-line bg-bg p-card-pad">
          <UserAvatar username={data.username} className="size-14 text-lead" />
          <div className="min-w-0">
            <h1 className="text-h3 break-words">{data.firstName} {data.lastName}</h1>
            <p className="mt-1 break-words text-small text-muted">
              u/{data.username}
              {/* The address's username, not data's, so karma loads alongside the profile instead of after it. */}
              <KarmaStat username={username} />
            </p>
          </div>
        </header>
      )}
      <section aria-labelledby="user-posts-title" className="grid gap-3">
        <h2 id="user-posts-title" className="font-text text-(length:--t-card) leading-[1.3] font-semibold text-ink">
          Posts by u/{name}
        </h2>
        <PostFeed authorUsername={username} label={`Posts by u/${name}`} emptyText={`u/${name} hasn't posted yet.`} />
      </section>
    </div>
  )
}
