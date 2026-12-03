import { Link, Outlet, ScrollRestoration } from 'react-router'
import { externalDocuments } from '@/shared/config/routes'
import { LinkProvider, type AppLinkProps } from '@/shared/ui/Link'
import { NotificationProvider } from '@/features/notifications/NotificationContext'
import { Seo } from './Seo'

/** Shared UI links (buttons, nav, footer) go through the router, except links to another document. */
function RouterLink({ href, ...rest }: AppLinkProps) {
  // the link text arrives in rest.children, which the rule cannot see
  // oxlint-disable-next-line jsx-a11y/anchor-has-content
  if (/^[a-z]+:/i.test(href) || externalDocuments.some(path => href === path || href.startsWith(path.endsWith('/') ? path : `${path}/`) || href.startsWith(`${path}?`) || href.startsWith(`${path}#`))) return <a href={href} {...rest} />
  return <Link to={href} {...rest} />
}

/**
 * Wraps every route: shared links (buttons, nav) go through the router. Back and forward return to where the page
 * was scrolled; any other navigation starts at the top (or at the `#hash` element, when it is already on the page).
 */
export function RootLayout() {
  return (
    <LinkProvider component={RouterLink}>
      <Seo />
      <ScrollRestoration />
      <NotificationProvider>
        <Outlet />
      </NotificationProvider>
    </LinkProvider>
  )
}
