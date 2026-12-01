// @vitest-environment jsdom
import html from '../../../index.html?raw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { initializeTheme, setTheme } from './useTheme'

let dark: boolean
let media: MediaQueryList
let stop: (() => void) | undefined

function browserPreference(isDark: boolean) {
  dark = isDark
  media.dispatchEvent(new Event('change'))
}

beforeEach(() => {
  dark = false
  media = Object.assign(new EventTarget(), {
    media: '(prefers-color-scheme: dark)', onchange: null,
    addListener: vi.fn(), removeListener: vi.fn(),
  }) as unknown as MediaQueryList
  Object.defineProperty(media, 'matches', { get: () => dark })
  vi.stubGlobal('matchMedia', vi.fn(() => media))
  localStorage.clear()
  delete document.documentElement.dataset.theme
})

afterEach(() => {
  stop?.()
  stop = undefined
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  localStorage.clear()
  delete document.documentElement.dataset.theme
})

describe('browser theme', () => {
  it('applies browser changes without requiring a mounted account menu', () => {
    stop = initializeTheme()
    expect(document.documentElement.dataset.theme).toBe('light')
    browserPreference(true)
    expect(document.documentElement.dataset.theme).toBe('dark')
    browserPreference(false)
    expect(document.documentElement.dataset.theme).toBe('light')
  })

  it('keeps a saved user choice until storage is cleared in another tab', () => {
    localStorage.setItem('levddit-theme', 'dark')
    stop = initializeTheme()
    expect(document.documentElement.dataset.theme).toBe('dark')
    browserPreference(false)
    expect(document.documentElement.dataset.theme).toBe('dark')
    window.dispatchEvent(new StorageEvent('storage', { key: null, newValue: null }))
    expect(document.documentElement.dataset.theme).toBe('light')
    browserPreference(true)
    expect(document.documentElement.dataset.theme).toBe('dark')
    window.dispatchEvent(new StorageEvent('storage', { key: 'levddit-theme', newValue: 'light' }))
    expect(document.documentElement.dataset.theme).toBe('light')
  })

  it('keeps a manual choice for the page when browser storage is blocked', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked') })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked') })
    stop = initializeTheme()
    expect(document.documentElement.dataset.theme).toBe('light')
    setTheme('dark')
    browserPreference(false)
    expect(document.documentElement.dataset.theme).toBe('dark')
  })

  it('applies the saved or browser preference before the app starts', () => {
    const script = html.match(/<script>([\s\S]*?)<\/script>/)?.[1]
    expect(script).toBeTruthy()
    const run = new Function('window', 'document', 'localStorage', script!)
    run(window, document, localStorage)
    expect(document.documentElement.dataset.theme).toBe('light')
    localStorage.setItem('levddit-theme', 'dark')
    run(window, document, localStorage)
    expect(document.documentElement.dataset.theme).toBe('dark')
    run(window, document, { getItem: () => { throw new Error('blocked') } })
    expect(document.documentElement.dataset.theme).toBe('light')
  })
})
