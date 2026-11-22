import { useEffect, useState, type ReactNode } from 'react'
import { apiPost, STEP_UP_CANCELLED_EVENT, STEP_UP_COMPLETED_EVENT, STEP_UP_EVENT } from '../api/client'
import { Modal } from '../components/ui'
import { useToast } from './toast'

export function StepUpProvider({ children }: { children: ReactNode }) {
  const { push } = useToast()
  const [open, setOpen] = useState(false)
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const handler = () => setOpen(true)
    window.addEventListener(STEP_UP_EVENT, handler)
    return () => window.removeEventListener(STEP_UP_EVENT, handler)
  }, [])

  const close = () => {
    if (busy) return
    setOpen(false)
    setPassword('')
    setError('')
    window.dispatchEvent(new CustomEvent(STEP_UP_CANCELLED_EVENT))
  }

  const submit = async () => {
    if (!password) return
    setBusy(true)
    setError('')
    try {
      await apiPost('/auth/step-up', { password })
      setPassword('')
      setOpen(false)
      window.dispatchEvent(new CustomEvent(STEP_UP_COMPLETED_EVENT))
      push({ title: 'Step-up verified', detail: 'Re-authentication is valid for 5 minutes.' })
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Re-authentication failed.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      {children}
      <Modal
        open={open}
        title="Verify your password"
        onClose={close}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={close} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={submit} disabled={busy || !password}>
              {busy ? 'Verifying…' : 'Verify'}
            </button>
          </>
        }
      >
        <p className="modal-copy">This action requires a recent password verification. The verification is valid for 5 minutes.</p>
        <label className="field field-full">
          <span>Current password</span>
          <input type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} autoFocus />
        </label>
        {error ? <div className="form-error">{error}</div> : null}
      </Modal>
    </>
  )
}
