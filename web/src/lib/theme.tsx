import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { safeStorageGet, safeStorageSet } from './safe'

export type ThemeMode = 'light' | 'dark' | 'system'

interface ThemeContextValue {
  mode: ThemeMode
  resolved: 'light' | 'dark'
  setMode: (mode: ThemeMode) => void
  toggle: () => void
}

const ThemeContext = createContext<ThemeContextValue | null>(null)

function resolve(mode: ThemeMode) {
  if (mode !== 'system') return mode
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

function isThemeMode(value: string | null): value is ThemeMode {
  return value === 'light' || value === 'dark' || value === 'system'
}

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [mode, setModeState] = useState<ThemeMode>(() => {
    const query = new URLSearchParams(window.location.search).get('theme')
    if (isThemeMode(query)) return query
    const stored = safeStorageGet('o365-theme')
    return isThemeMode(stored) ? stored : 'system'
  })
  const [resolved, setResolved] = useState<'light' | 'dark'>(() => resolve(mode))

  useEffect(() => {
    const next = resolve(mode)
    setResolved(next)
    document.documentElement.dataset.theme = next
    safeStorageSet('o365-theme', mode)
    const media = window.matchMedia('(prefers-color-scheme: dark)')
    const onChange = () => {
      if (mode === 'system') {
        const actual = resolve('system')
        setResolved(actual)
        document.documentElement.dataset.theme = actual
      }
    }
    media.addEventListener('change', onChange)
    return () => media.removeEventListener('change', onChange)
  }, [mode])

  const value = useMemo<ThemeContextValue>(() => ({
    mode,
    resolved,
    setMode: setModeState,
    toggle: () => setModeState(resolved === 'dark' ? 'light' : 'dark'),
  }), [mode, resolved])

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>
}

export function useTheme() {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme must be used inside ThemeProvider')
  return ctx
}
