import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { safeStorageGet, safeStorageSet } from './safe'

export type ThemeMode = 'light' | 'dark' | 'system'
export type ResolvedTheme = 'light' | 'dark'
export type SurfaceStyle = 'classic' | 'mica'

interface ThemeContextValue {
  mode: ThemeMode
  resolved: ResolvedTheme
  setMode: (mode: ThemeMode) => void
  toggle: () => void
  surface: SurfaceStyle
  setSurface: (surface: SurfaceStyle) => void
  toggleSurface: () => void
}

const ThemeContext = createContext<ThemeContextValue | null>(null)

function resolve(mode: ThemeMode): ResolvedTheme {
  if (mode !== 'system') return mode
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

function isThemeMode(value: string | null): value is ThemeMode {
  return value === 'light' || value === 'dark' || value === 'system'
}

function isSurfaceStyle(value: string | null): value is SurfaceStyle {
  return value === 'classic' || value === 'mica'
}

export function ThemeProvider({ children }: { children: ReactNode }) {
  const [mode, setModeState] = useState<ThemeMode>(() => {
    const query = new URLSearchParams(window.location.search).get('theme')
    if (isThemeMode(query)) return query
    const stored = safeStorageGet('o365-theme')
    return isThemeMode(stored) ? stored : 'system'
  })
  const [resolved, setResolved] = useState<ResolvedTheme>(() => resolve(mode))
  const [surface, setSurfaceState] = useState<SurfaceStyle>(() => {
    const query = new URLSearchParams(window.location.search).get('surface')
    if (isSurfaceStyle(query)) return query
    const stored = safeStorageGet('o365-surface')
    return isSurfaceStyle(stored) ? stored : 'classic'
  })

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

  useEffect(() => {
    document.documentElement.dataset.surface = surface
    safeStorageSet('o365-surface', surface)
  }, [surface])

  useEffect(() => {
    const syncVisibility = () => {
      document.documentElement.dataset.pageHidden = document.hidden ? '1' : '0'
    }
    syncVisibility()
    document.addEventListener('visibilitychange', syncVisibility)
    return () => document.removeEventListener('visibilitychange', syncVisibility)
  }, [])

  const value = useMemo<ThemeContextValue>(() => ({
    mode,
    resolved,
    setMode: setModeState,
    toggle: () => setModeState(resolved === 'dark' ? 'light' : 'dark'),
    surface,
    setSurface: setSurfaceState,
    toggleSurface: () => setSurfaceState((prev) => (prev === 'mica' ? 'classic' : 'mica')),
  }), [mode, resolved, surface])

  return <ThemeContext.Provider value={value}>{children}</ThemeContext.Provider>
}

export function useTheme() {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme must be used inside ThemeProvider')
  return ctx
}
