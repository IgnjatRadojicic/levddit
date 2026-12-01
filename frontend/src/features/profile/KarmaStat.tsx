import { useQuery } from '@tanstack/react-query'
import { getUserKarma } from '@/shared/api/profile'
import { queryKeys } from '@/shared/api/queryKeys'

const compact = new Intl.NumberFormat('en', { notation: 'compact', maximumFractionDigits: 1 })

/**
 * ` · 12 karma`, meant to follow `u/username` on a profile header; hovering shows the post/comment split.
 * Karma is extra information, so a failed request hides it (separator included) instead of breaking the profile.
 */
export function KarmaStat({ username }: { username: string }) {
  const { data, isPending, error } = useQuery({
    queryKey: queryKeys.profile.karma(username),
    queryFn: () => getUserKarma(username),
  })

  if (error) return null
  if (isPending) {
    return (
      <span aria-hidden="true">
        {' · '}
        <span className="inline-block h-3 w-14 animate-pulse rounded-sm bg-surface align-middle" />
      </span>
    )
  }

  const split = `${data.postKarma} from posts, ${data.commentKarma} from comments`
  return (
    <span>
      {' · '}
      <span title={split}>{compact.format(data.karma)} karma</span>
      <span className="sr-only"> ({split})</span>
    </span>
  )
}
