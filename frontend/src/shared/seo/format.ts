export function normalizeText(value?: string | null): string {
  return (value ?? '').replace(/\s+/gu, ' ').trim()
}

/** Plain text only: React escapes the result when it renders head attributes. */
export function descriptionExcerpt(value?: string | null, fallback = 'Explore posts and communities on Levddit.'): string {
  const text = normalizeText(value) || normalizeText(fallback)
  if (Array.from(text).length <= 160) return text
  const prefix = Array.from(text).slice(0, 159).join('')
  const boundary = prefix.lastIndexOf(' ')
  return `${(boundary > 0 ? prefix.slice(0, boundary) : prefix).trimEnd()}…`
}
