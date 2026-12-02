/** Used at build time; an origin is configured, never inferred from a visitor's address. */
export function publicOrigin(value: string | undefined, development: boolean): string {
  const configured = value?.trim() || (development ? 'http://localhost:3000' : '')
  if (!configured) throw new Error('APP_PUBLIC_URL is required for frontend production builds.')
  const url = new URL(configured)
  if (!['http:', 'https:'].includes(url.protocol) || url.username || url.password || url.pathname !== '/' || url.search || url.hash) {
    throw new Error('APP_PUBLIC_URL must be an HTTP(S) origin without credentials, path, query, or fragment.')
  }
  return url.origin
}
