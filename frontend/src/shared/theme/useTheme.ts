import { useSyncExternalStore } from 'react'

export type Theme = 'dark' | 'light'
const storageKey = 'levddit-theme'
const changeEvent = 'levddit-theme-change'

function getTheme(): Theme {
  return document.documentElement.dataset.theme === 'light' ? 'light' : 'dark'
}

export function setTheme(theme: Theme) {
  document.documentElement.dataset.theme = theme
  try {
    localStorage.setItem(storageKey, theme)
  } catch { /* The preference still works for this page when storage is unavailable. */ }
  window.dispatchEvent(new Event(changeEvent))
}

function subscribe(onChange: () => void) {
  const onStorage = (event: StorageEvent) => {
    if (event.key !== storageKey && event.key !== null) return
    document.documentElement.dataset.theme = event.newValue === 'light' ? 'light' : 'dark'
    onChange()
  }
  window.addEventListener(changeEvent, onChange)
  window.addEventListener('storage', onStorage)
  return () => {
    window.removeEventListener(changeEvent, onChange)
    window.removeEventListener('storage', onStorage)
  }
}

export function useTheme() {
  const theme = useSyncExternalStore(subscribe, getTheme, () => 'dark' as const)
  return { theme, toggleTheme: () => setTheme(theme === 'dark' ? 'light' : 'dark') }
}
