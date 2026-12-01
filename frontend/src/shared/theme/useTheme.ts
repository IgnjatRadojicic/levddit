import { useSyncExternalStore } from 'react'

export type Theme = 'dark' | 'light'
const storageKey = 'levddit-theme'
const changeEvent = 'levddit-theme-change'
let override: Theme | null = null

function validTheme(value: string | null): Theme | null {
  return value === 'dark' || value === 'light' ? value : null
}

function getTheme(): Theme {
  return document.documentElement.dataset.theme === 'light' ? 'light' : 'dark'
}

function applyTheme(theme: Theme) {
  document.documentElement.dataset.theme = theme
  window.dispatchEvent(new Event(changeEvent))
}

/** Follow the browser preference until the user chooses a theme. Called once by the app entry point. */
export function initializeTheme() {
  const media = typeof window.matchMedia === 'function' ? window.matchMedia('(prefers-color-scheme: dark)') : null
  const browserTheme = (): Theme => media ? (media.matches ? 'dark' : 'light') : 'dark'
  try {
    override = validTheme(localStorage.getItem(storageKey))
  } catch {
    override = null
  }
  applyTheme(override ?? browserTheme())

  const onBrowserChange = () => {
    if (override === null) applyTheme(browserTheme())
  }
  const onStorage = (event: StorageEvent) => {
    if (event.key !== storageKey && event.key !== null) return
    override = validTheme(event.newValue)
    applyTheme(override ?? browserTheme())
  }
  media?.addEventListener('change', onBrowserChange)
  window.addEventListener('storage', onStorage)
  return () => {
    media?.removeEventListener('change', onBrowserChange)
    window.removeEventListener('storage', onStorage)
  }
}

export function setTheme(theme: Theme) {
  override = theme
  try {
    localStorage.setItem(storageKey, theme)
  } catch { /* Keep the override for this page when storage is unavailable. */ }
  applyTheme(theme)
}

function subscribe(onChange: () => void) {
  window.addEventListener(changeEvent, onChange)
  return () => window.removeEventListener(changeEvent, onChange)
}

export function useTheme() {
  const theme = useSyncExternalStore(subscribe, getTheme, () => 'dark' as const)
  return { theme, toggleTheme: () => setTheme(theme === 'dark' ? 'light' : 'dark') }
}
