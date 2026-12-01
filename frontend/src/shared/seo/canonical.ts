/** Keep only route parameters that actually select content; omit tracking and first-page defaults. */
export function canonicalUrl(origin: string, path: string, search = ''): string {
  const url = new URL(origin)
  // Assigning pathname prevents an untrusted path from replacing the configured origin.
  url.pathname = path.split(/[?#]/u, 1)[0] || '/'
  const source = new URLSearchParams(search)
  const params = new URLSearchParams()
  const page = (key: string) => {
    const value = Number(source.get(key) ?? 0)
    if (Number.isSafeInteger(value) && value > 0) params.set(key, String(value))
  }
  const choice = (key: string, values: readonly string[]) => {
    const value = source.get(key)
    if (value && values.includes(value)) params.set(key, value)
  }
  if (url.pathname === '/') {
    choice('view', ['top', 'following'])
    if (params.get('view') === 'top') choice('period', ['ALL'])
    else {
      if (params.get('view') === 'following') choice('sort', ['top'])
      page('page')
    }
  } else if (url.pathname.replace(/\/$/u, '') === '/communities') {
    choice('view', ['posts', 'communities', 'joined'])
    if (params.get('view') !== 'joined') {
      const query = source.get('q')?.trim()
      if (query) params.set('q', query)
      choice('sort', ['top'])
    }
    if (!['communities', 'joined'].includes(params.get('view') ?? '')) page('postsPage')
    if (params.get('view') !== 'posts') page('communitiesPage')
  } else if (/^\/(l|u)\/[^/]+\/?$/u.test(url.pathname)) {
    page('page')
  }
  url.search = params.toString()
  url.hash = ''
  return url.href
}
