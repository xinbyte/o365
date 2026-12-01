import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import './styles/tokens.css'
import './styles/global.css'
import './styles/app.css'
import './styles/polish.css'

try {
  const params = new URLSearchParams(window.location.search)
  const queryTheme = params.get('theme')
  const stored = queryTheme === 'light' || queryTheme === 'dark' || queryTheme === 'system'
    ? queryTheme
    : localStorage.getItem('o365-theme')
  const system = window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
  document.documentElement.dataset.theme = stored === 'system' || !stored ? system : stored
  const querySurface = params.get('surface')
  const storedSurface = querySurface === 'classic' || querySurface === 'mica'
    ? querySurface
    : localStorage.getItem('o365-surface')
  document.documentElement.dataset.surface = storedSurface === 'mica' ? 'mica' : 'classic'
} catch {
  // Theme and surface are optional; ignore storage/privacy-mode failures.
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
