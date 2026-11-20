import { useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { AlertCircle, CheckCircle2, Loader2, Mail } from 'lucide-react'
import { BrandGlyph } from '../components/icons'
import { ApiError, apiGet, apiPost } from '../api/client'

interface InviteStatus {
  valid: boolean
  message: string
}

export default function InviteRedeemPage() {
  const [params] = useSearchParams()
  const inviteCd = (params.get('inviteCd') ?? '').trim()
  const [status, setStatus] = useState<InviteStatus | null>(null)
  const [statusLoading, setStatusLoading] = useState(Boolean(inviteCd))
  const [displayName, setDisplayName] = useState('')
  const [mailNickname, setMailNickname] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState('')
  const [createdUpn, setCreatedUpn] = useState('')
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    if (!inviteCd) {
      setStatusLoading(false)
      return
    }
    let active = true
    apiGet<{ data: InviteStatus }>(`/invitations/register/${encodeURIComponent(inviteCd)}`)
      .then((result) => { if (active) setStatus(result.data) })
      .catch(() => { if (active) setStatus({ valid: false, message: 'Unable to check this invitation.' }) })
      .finally(() => { if (active) setStatusLoading(false) })
    return () => { active = false }
  }, [inviteCd])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setError('')
    if (password !== confirmPassword) {
      setError('Passwords do not match.')
      return
    }
    setSubmitting(true)
    try {
      const result = await apiPost<{ data: { ok: boolean; message: string; upn?: string } }>('/invitations/register', {
        inviteCd,
        displayName,
        mailNickname,
        password,
      })
      if (!result.data.ok) {
        setError(result.data.message || 'Unable to create the account.')
        return
      }
      setCreatedUpn(result.data.upn ?? result.data.message)
    } catch (err) {
      if (err instanceof ApiError && err.status === 429) setError('Too many attempts. Try again later.')
      else setError(err instanceof Error ? err.message : 'Unable to create the account.')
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
            <span>Invitation</span>
          </div>
        </div>

        {!inviteCd ? (
          <>
            <div className="login-heading">
              <h1>Invitation required</h1>
              <p>Open the invitation link you received to create your account.</p>
            </div>
            <Link to="/" className="btn btn-secondary login-submit">Back to sign in</Link>
          </>
        ) : createdUpn ? (
          <>
            <div className="login-heading">
              <h1>Account created</h1>
              <p>Your account is ready. Use your new credentials to sign in.</p>
            </div>
            <div className="login-success"><CheckCircle2 size={16} /> <span>{createdUpn}</span></div>
            <Link to="/" className="btn btn-primary login-submit">Go to sign in</Link>
          </>
        ) : statusLoading ? (
          <div className="boot-screen"><Loader2 size={24} className="spin" /><span>Checking invitation…</span></div>
        ) : status && !status.valid ? (
          <>
            <div className="login-heading">
              <h1>Invitation unavailable</h1>
              <p>{status.message}</p>
            </div>
            <Link to="/" className="btn btn-secondary login-submit">Back to sign in</Link>
          </>
        ) : (
          <>
            <div className="login-heading">
              <h1>Create your account</h1>
              <p>Complete the invitation to create your Microsoft 365 account.</p>
            </div>
            <form className="login-form" onSubmit={submit}>
              <label className="login-field">
                <span>Display name</span>
                <input value={displayName} onChange={(event) => setDisplayName(event.target.value)} autoComplete="name" required />
              </label>
              <label className="login-field">
                <span>Email prefix</span>
                <input value={mailNickname} onChange={(event) => setMailNickname(event.target.value)} autoComplete="username" pattern="[A-Za-z0-9._-]+" required />
              </label>
              <label className="login-field">
                <span>Password</span>
                <input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="new-password" minLength={8} required />
              </label>
              <label className="login-field">
                <span>Confirm password</span>
                <input type="password" value={confirmPassword} onChange={(event) => setConfirmPassword(event.target.value)} autoComplete="new-password" minLength={8} required />
              </label>
              {error ? <div className="login-error"><AlertCircle size={14} /> {error}</div> : null}
              <button className="btn btn-primary login-submit" type="submit" disabled={submitting}>
                {submitting ? <Loader2 size={16} className="spin" /> : <Mail size={16} />}
                {submitting ? 'Creating account…' : 'Create account'}
              </button>
            </form>
            <div className="login-hint"><span className="mono">{inviteCd}</span></div>
          </>
        )}
      </div>
    </div>
  )
}
