import { createContext, useContext, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { AlertCircle, Loader2, LogIn } from 'lucide-react'
import { ApiError, AUTH_EXPIRED_EVENT, apiGet, apiPost, IS_BACKEND } from '../api/client'
import { BrandGlyph } from '../components/icons'

interface AuthUser {
  username: string
  authorities?: Array<{ authority: string }>
  role?: 'ADMIN' | 'OPERATOR' | 'VIEWER'
  capabilities?: string[]
  mode?: 'demo' | 'real'
}

interface AuthContextValue {
  user: AuthUser | null
  loading: boolean
  role: 'ADMIN' | 'OPERATOR' | 'VIEWER'
  isAdmin: boolean
  canWrite: boolean
  capabilities: string[]
  can: (capability: string) => boolean
  login: (username: string, password: string) => Promise<void>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(IS_BACKEND ? null : { username: 'demo' })
  const [loading, setLoading] = useState(IS_BACKEND)

  useEffect(() => {
    if (!IS_BACKEND) return
    let active = true
    apiGet<{ data: AuthUser }>('/auth/me')
      .then((result) => { if (active) setUser(result.data) })
      .catch(() => { if (active) setUser(null) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [])

  useEffect(() => {
    if (!IS_BACKEND) return
    const handler = () => setUser(null)
    window.addEventListener(AUTH_EXPIRED_EVENT, handler)
    return () => window.removeEventListener(AUTH_EXPIRED_EVENT, handler)
  }, [])

  const role = user?.role ?? (IS_BACKEND ? 'VIEWER' : 'ADMIN')
  const capabilities = user?.capabilities ?? (!IS_BACKEND ? ['*'] : [])
  const value = useMemo<AuthContextValue>(() => ({
    user,
    loading,
    role,
    isAdmin: role === 'ADMIN',
    canWrite: role === 'ADMIN' || role === 'OPERATOR',
    capabilities,
    can: (capability: string) => capabilities.includes('*') || capabilities.includes(capability),
    login: async (username, password) => {
      await apiPost('/auth/login', { username, password })
      const result = await apiGet<{ data: AuthUser }>('/auth/me')
      setUser(result.data)
    },
    logout: async () => {
      await apiPost('/auth/logout')
      setUser(null)
    },
  }), [user, loading, role, capabilities])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}

export function AuthGate({ children }: { children: ReactNode }) {
  const { user, loading } = useAuth()
  if (!IS_BACKEND) return <>{children}</>
  if (loading) {
    return (
      <div className="boot-screen">
        <Loader2 size={24} className="spin" />
        <span>Connecting to backend…</span>
      </div>
    )
  }
  if (!user) return <LoginScreen />
  return <>{children}</>
}

function LoginScreen() {
  const { login } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [setupMode, setSetupMode] = useState(false)
  const [setupAvailable, setSetupAvailable] = useState(false)
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    if (!IS_BACKEND) return
    apiGet<{ data: { available: boolean } }>('/auth/setup')
      .then((result) => setSetupAvailable(Boolean(result.data.available)))
      .catch(() => setSetupAvailable(false))
  }, [])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setSubmitting(true)
    setError('')
    try {
      if (setupMode) {
        if (password !== confirmPassword) {
          setError('Passwords do not match.')
          return
        }
        await apiPost('/auth/setup', { username, password })
        await login(username, password)
      } else {
        await login(username, password)
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) setError('Invalid username or password.')
      else if (err instanceof ApiError && err.status === 429) setError('Too many attempts. Try again later.')
      else if (err instanceof ApiError && err.status === 409) setError('That username is already taken.')
      else if (err instanceof ApiError && err.status === 403) setError('First-time setup is not available on this server.')
      else setError('Unable to sign in. Is the backend running?')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="login-page">
      <div className="login-card">
        <div className="login-brand">
          <span className="brand-mark"><BrandGlyph size={20} /></span>
          <div>
            <strong>O365 Admin</strong>
            <span>Tenant operations</span>
          </div>
        </div>
        <div className="login-heading">
          <h1>{setupMode ? 'Create administrator' : 'Sign in to O365 Admin'}</h1>
          <p>{setupMode ? 'Create the first platform administrator for this installation.' : 'Manage tenants, users, licenses, and domains from one console.'}</p>
        </div>
        <form className="login-form" onSubmit={submit}>
          <label className="login-field">
            <span>Username</span>
            <input value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" required />
          </label>
          <label className="login-field">
            <span>Password</span>
            <input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete={setupMode ? 'new-password' : 'current-password'} required />
          </label>
          {setupMode ? (
            <label className="login-field">
              <span>Confirm password</span>
              <input type="password" value={confirmPassword} onChange={(event) => setConfirmPassword(event.target.value)} autoComplete="new-password" required />
            </label>
          ) : null}
          {error ? <div className="login-error"><AlertCircle size={14} /> {error}</div> : null}
          <button className="btn btn-primary login-submit" type="submit" disabled={submitting}>
            {submitting ? <Loader2 size={16} className="spin" /> : <LogIn size={16} />}
            {submitting ? (setupMode ? 'Creating…' : 'Signing in…') : (setupMode ? 'Create administrator' : 'Sign in')}
          </button>
        </form>
        {setupAvailable ? (
          <div className="login-hint">
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => { setSetupMode(!setupMode); setError('') }}>
              {setupMode ? 'Back to sign in' : 'First-time setup'}
            </button>
          </div>
        ) : null}
      </div>
    </div>
  )
}
