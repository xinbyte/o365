import { createContext, useContext, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { AlertCircle, Loader2, LogIn, ShieldCheck } from 'lucide-react'
import { ApiError, apiGet, apiPost, IS_BACKEND } from '../api/client'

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
      try { await apiPost('/auth/logout') } finally { setUser(null) }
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
  const [username, setUsername] = useState('admin')
  const [password, setPassword] = useState('demo123')
  const [error, setError] = useState('')
  const [submitting, setSubmitting] = useState(false)

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setSubmitting(true)
    setError('')
    try {
      await login(username, password)
    } catch (err) {
      setError(err instanceof ApiError && err.status === 401 ? 'Invalid username or password.' : 'Unable to sign in. Is the backend running?')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="login-page">
      <div className="login-card">
        <div className="login-brand">
          <span className="brand-mark">O</span>
          <div>
            <strong>O365 Admin</strong>
            <span>Tenant operations</span>
          </div>
        </div>
        <div className="login-heading">
          <h1>Sign in to O365 Admin</h1>
          <p>Manage tenants, users, licenses, and domains from one console.</p>
        </div>
        <form className="login-form" onSubmit={submit}>
          <label className="login-field">
            <span>Username</span>
            <input value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" required />
          </label>
          <label className="login-field">
            <span>Password</span>
            <input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" required />
          </label>
          {error ? <div className="login-error"><AlertCircle size={14} /> {error}</div> : null}
          <button className="btn btn-primary login-submit" type="submit" disabled={submitting}>
            {submitting ? <Loader2 size={16} className="spin" /> : <LogIn size={16} />}
            {submitting ? 'Signing in…' : 'Sign in'}
          </button>
        </form>
        <div className="login-hint">
          <ShieldCheck size={14} />
          <span>Demo credentials: <b>admin</b> / <b>demo123</b></span>
        </div>
      </div>
    </div>
  )
}
