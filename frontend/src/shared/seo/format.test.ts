import { describe, expect, it } from 'vitest'
import { canonicalUrl } from './canonical'
import { descriptionExcerpt, normalizeText } from './format'
import { publicOrigin } from './origin'

describe('public metadata formatting', () => {
  it('normalizes text, keeps short text intact, and supplies fallbacks', () => {
    expect(normalizeText('  hello\n\t world ')).toBe('hello world')
    expect(descriptionExcerpt(' short\nbody ')).toBe('short body')
    expect(descriptionExcerpt(null, ' Read this discussion. ')).toBe('Read this discussion.')
    const excerpt = descriptionExcerpt('A useful discussion about frontend performance. '.repeat(8))
    expect(excerpt.length).toBeLessThanOrEqual(160)
    expect(excerpt.endsWith('…')).toBe(true)
    expect('A useful discussion about frontend performance. '.repeat(8)).toContain(excerpt.slice(0, -1))
    expect(descriptionExcerpt('😀'.repeat(200))).not.toContain('\uFFFD')
  })

  it('uses a configured origin and rejects ambiguous or unsafe configuration', () => {
    expect(publicOrigin('https://forum.example/', false)).toBe('https://forum.example')
    expect(publicOrigin(undefined, true)).toBe('http://localhost:3000')
    for (const origin of [undefined, 'https://forum.example/sub', 'https://user:pass@forum.example', 'https://forum.example/?q=x', 'javascript:alert(1)']) {
      expect(() => publicOrigin(origin, false)).toThrow()
    }
  })

  it('removes fragments and tracking but preserves meaningful pagination and filters', () => {
    const origin = 'https://forum.example'
    expect(canonicalUrl(origin, '/posts/42#comments', '?utm_source=email&fbclid=123&page=5')).toBe(`${origin}/posts/42`)
    expect(canonicalUrl(origin, '/', '?page=2&utm_campaign=launch')).toBe(`${origin}/?page=2`)
    expect(canonicalUrl(origin, '/l/frontend', '?page=0')).toBe(`${origin}/l/frontend`)
    expect(canonicalUrl(origin, '/u/Ana', '?page=3')).toBe(`${origin}/u/Ana?page=3`)
    expect(canonicalUrl(origin, '/communities', '?communitiesPage=2&postsPage=3&q=web+dev&sort=top&utm_source=x'))
      .toBe(`${origin}/communities?q=web+dev&sort=top&postsPage=3&communitiesPage=2`)
    expect(canonicalUrl(origin, '/communities', '?view=posts&communitiesPage=2&postsPage=1'))
      .toBe(`${origin}/communities?view=posts&postsPage=1`)
    expect(canonicalUrl(origin, '/', '?view=top&period=ALL&page=2')).toBe(`${origin}/?view=top&period=ALL`)
    expect(canonicalUrl(origin, '/l/web', '?page=-2')).toBe(`${origin}/l/web`)
    expect(canonicalUrl(origin, '//untrusted.example/posts/1')).toBe(`${origin}//untrusted.example/posts/1`)
  })
})
