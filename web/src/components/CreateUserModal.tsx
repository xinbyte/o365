import { useEffect, useState, type FormEvent } from 'react'
import type { User } from '../types'
import { Modal } from './ui'

export function CreateUserModal({
  open,
  tenantId,
  tenantName,
  domain,
  licenseOptions,
  roleOptions,
  onClose,
  onCreate,
}: {
  open: boolean
  tenantId: string
  tenantName: string
  domain: string
  licenseOptions: Array<{ id: string; name: string }>
  roleOptions: string[]
  onClose: () => void
  onCreate: (user: User, password: string) => void | Promise<void>
}) {
  const [name, setName] = useState('')
  const [prefix, setPrefix] = useState('')
  const [password, setPassword] = useState('')
  const [license, setLicense] = useState(licenseOptions[0]?.id ?? 'None')
  const [role, setRole] = useState('—')

  useEffect(() => {
    if (licenseOptions.length && license === 'None') setLicense(licenseOptions[0].id)
  }, [licenseOptions, license])

  useEffect(() => {
    if (open) return
    setName('')
    setPrefix('')
    setPassword('')
    setLicense(licenseOptions[0]?.id ?? 'None')
    setRole('—')
    // Reset only when the modal closes; licenseOptions changes while closed must not loop.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open])

  const [submitting, setSubmitting] = useState(false)
  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (submitting || !name.trim() || !prefix.trim() || password.length < 8) return
    const id = `new-${Date.now()}`
    const selected = licenseOptions.find((option) => option.id === license)
    setSubmitting(true)
    try {
      await Promise.resolve(onCreate({
        id,
        tenantId,
        name: name.trim(),
        upn: `${prefix.trim()}@${domain}`,
        status: 'Enabled',
        licenses: selected ? [selected.name] : [],
        licenseIds: selected ? [selected.id] : [],
        role,
        location: 'US',
        lastSignIn: 'Never',
        created: new Date().toISOString().slice(0, 10),
        initials: name.trim().split(' ').map((part) => part[0]).slice(0, 2).join('').toUpperCase(),
        color: '#0F6CBD',
      }, password))
      setName('')
      setPrefix('')
      setPassword('')
      setLicense(licenseOptions[0]?.id ?? 'None')
      setRole('—')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal
      open={open}
      title={`Create user in ${tenantName}`}
      onClose={onClose}
      footer={
        <>
          <button className="btn btn-secondary btn-sm" onClick={onClose}>Cancel</button>
          <button className="btn btn-primary btn-sm" form="create-user-form" type="submit" disabled={submitting}>{submitting ? "Creating…" : "Create user"}</button>
        </>
      }
    >
      <form id="create-user-form" className="form-grid" onSubmit={submit}>
        <label className="field"><span>Display name</span><input value={name} onChange={(event) => setName(event.target.value)} placeholder="Alice Chen" required /></label>
        <label className="field"><span>Mail nickname</span><input value={prefix} onChange={(event) => setPrefix(event.target.value)} placeholder="alice.chen" required /></label>
        <label className="field"><span>Initial password</span><input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="new-password" minLength={8} required /></label>
        <label className="field field-full"><span>Domain</span><input value={domain} readOnly /></label>
        <label className="field"><span>License</span><select value={license} onChange={(event) => setLicense(event.target.value)}>{licenseOptions.map((option) => <option key={option.id} value={option.id}>{option.name}</option>)}<option value="None">None</option></select></label>
        <label className="field"><span>Initial role</span><select value={role} onChange={(event) => setRole(event.target.value)}><option value="—">No administrator role</option>{roleOptions.map((roleName) => <option key={roleName} value={roleName}>{roleName}</option>)}</select></label>
        <p className="field-help field-full">Use a unique password of at least 8 characters. The user must change it at first sign-in when FORCE_CHANGE_PASSWORD is enabled.</p>
      </form>
    </Modal>
  )
}
