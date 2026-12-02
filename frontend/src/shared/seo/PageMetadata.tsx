import { useLocation } from 'react-router'
import { descriptionExcerpt, normalizeText } from './format'
import { canonicalUrl } from './canonical'
import { publicOrigin } from './origin'

export interface PageMetadataProps {
  title: string
  description: string
  path?: string
  type?: 'website' | 'article' | 'profile'
}

/** One instance per active page, including its loading/error state. No independent data fetching. */
export function PageMetadata({ title, description, path, type = 'website' }: PageMetadataProps) {
  const location = useLocation()
  const origin = publicOrigin(import.meta.env.VITE_PUBLIC_ORIGIN, import.meta.env.DEV)
  const pageTitle = normalizeText(title) || 'Levddit'
  const fullTitle = pageTitle === 'Levddit' ? pageTitle : `${pageTitle} | Levddit`
  const excerpt = descriptionExcerpt(description)
  const canonical = canonicalUrl(origin, path ?? location.pathname, location.search)
  return (
    <>
      <title>{fullTitle}</title>
      <meta name="description" content={excerpt} />
      <link rel="canonical" href={canonical} />
      <meta property="og:title" content={fullTitle} />
      <meta property="og:description" content={excerpt} />
      <meta property="og:url" content={canonical} />
      <meta property="og:type" content={type} />
      <meta property="og:site_name" content="Levddit" />
      <meta property="og:image" content={`${origin}/brand/levi9-mark.png`} />
      <meta property="og:image:alt" content="Levi9 logo, the Levddit community brand" />
    </>
  )
}
