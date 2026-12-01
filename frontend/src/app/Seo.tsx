import { matchPath, useLocation } from 'react-router'
import { COMMUNITY_PATTERN, POST_PATTERN, routes, USER_PATTERN } from '@/shared/config/routes'

/** Public content can be indexed; utility and unknown routes should not appear in search results. */
export function Seo() {
  const { pathname } = useLocation()
  const indexable = [routes.home, routes.communities, COMMUNITY_PATTERN, POST_PATTERN, USER_PATTERN]
    .some(path => matchPath({ path, end: true }, pathname))

  return indexable ? null : <meta name="robots" content="noindex, follow" />
}
