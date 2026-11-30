import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react'
import { Mail, ShieldCheck, Trash2, UserCog, UserX } from 'lucide-react'
import type { User, UserStatus } from '../types'
import { useAuditEvents } from '../lib/data'
import { Avatar, Badge, Drawer, Tabs } from './ui'

export type DrawerTab = 'overview' | 'profile' | 'roles' | 'licenses' | 'activity'

function formatLastSignIn(value: string) {
  if (!value || value === '—' || value === 'Never') return value || '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString()
}

export function KeyRoundIcon() {
  return <ShieldCheck size={14} />
}

export function UserDrawer({
  user,
  tenantId,
  tab,
  onTab,
  onClose,
  licenseOptions,
  licenseBusy,
  roleBusy,
  onLicenseChange,
  onRoleChange,
  onProfileChange,
  onStatus,
  onDelete,
  roleOptions,
  canWrite,
  canManageRoles,
}: {
  user: User | null
  tenantId: string
  tab: DrawerTab
  onTab: (tab: DrawerTab) => void
  onClose: () => void
  licenseOptions: Array<{ id: string; name: string }>
  licenseBusy: boolean
  roleBusy: boolean
  roleOptions: string[]
  canWrite: boolean
  canManageRoles: boolean
  onLicenseChange: (user: User, add: string[], remove: string[]) => Promise<boolean>
  onRoleChange: (role: string) => Promise<boolean>
  onProfileChange: (profile: Record<string, unknown>) => Promise<boolean>
  onStatus: (status: UserStatus) => void
  onDelete: () => void
}) {
  if (!user) return null
  return (
    <Drawer
      open={Boolean(user)}
      title={user.name}
      subtitle={user.upn}
      onClose={onClose}
      footer={
        <>
          <button className="btn btn-secondary btn-sm" disabled={!canWrite} onClick={() => onStatus(user.status === 'Enabled' ? 'Disabled' : 'Enabled')}>
            {user.status === 'Enabled' ? <UserX size={14} /> : <ShieldCheck size={14} />}
            {user.status === 'Enabled' ? 'Disable' : 'Enable'}
          </button>
          <button className="btn btn-danger btn-sm" disabled={!canWrite} onClick={onDelete}><Trash2 size={14} /> Delete</button>
        </>
      }
    >
      <div className="drawer-profile">
        <Avatar initials={user.initials} color={user.color} size="lg" />
        <div>
          <Badge tone={user.status === 'Enabled' ? 'success' : user.status === 'Disabled' ? 'neutral' : 'warning'} dot>{user.status}</Badge>
          <p>{user.location} · Created {user.created}</p>
        </div>
      </div>
      <Tabs
        tabs={[
          { id: 'overview', label: 'Overview' },
          { id: 'profile', label: 'Profile' },
          { id: 'roles', label: 'Roles' },
          { id: 'licenses', label: 'Licenses' },
          { id: 'activity', label: 'Activity' },
        ]}
        active={tab}
        onChange={onTab}
      />
      {tab === 'overview' ? (
        <div className="drawer-section">
          <div className="detail-grid">
            <div><span>UPN</span><strong>{user.upn}</strong></div>
            <div><span>User ID</span><strong className="mono">{user.id.toUpperCase()}</strong></div>
            <div><span>Usage location</span><strong>{user.location}</strong></div>
            <div><span>Last sign-in</span><strong>{formatLastSignIn(user.lastSignIn)}</strong></div>
          </div>
          <div className="drawer-subcard">
            <div className="drawer-subhead"><strong>Risk & status</strong><Badge tone="success">No risk flags</Badge></div>
            <p>Last sign-in is shown only when Microsoft Graph returns signInActivity. MFA and conditional access data are not available. This panel does not infer account risk.</p>
          </div>
        </div>
      ) : null}
      {tab === 'profile' ? (
        <UserProfileEditor user={user} canWrite={canWrite} onSave={onProfileChange} />
      ) : null}
      {tab === 'roles' ? (
        <UserRoleEditor user={user} busy={roleBusy} roleOptions={roleOptions} canWrite={canManageRoles} onChange={onRoleChange} />
      ) : null}
      {tab === 'licenses' ? (
        <UserLicenseEditor user={user} options={licenseOptions} busy={licenseBusy} canWrite={canWrite} onChange={onLicenseChange} />
      ) : null}
      {tab === 'activity' ? (
        <UserActivity tenantId={tenantId} user={user} />
      ) : null}
    </Drawer>
  )
}

function UserActivity({ tenantId, user }: { tenantId: string; user: User }) {
  const { events, loading } = useAuditEvents({ tenantId, size: 50 })
  const relevant = events.filter((event) => event.target === user.upn || event.target === user.id || event.target.includes(user.upn))

  return (
    <div className="drawer-section">
      <div className="timeline">
        {relevant.length ? relevant.slice(0, 10).map((event) => (
          <div className="timeline-item" key={event.id}>
            <span className={`timeline-dot ${event.result}`} />
            <div className="timeline-main"><strong>{event.action}</strong><span>{event.detail || event.target}</span></div>
            <div className="timeline-meta"><span>{event.actor}</span><small>{event.time}</small></div>
          </div>
        )) : <div className="inline-empty">{loading ? 'Loading activity…' : 'No audit events for this user yet.'}</div>}
      </div>
    </div>
  )
}

function UserProfileEditor({
  user,
  canWrite,
  onSave,
}: {
  user: User
  canWrite: boolean
  onSave: (profile: Record<string, unknown>) => Promise<boolean>
}) {
  const [busy, setBusy] = useState(false)
  const [form, setForm] = useState({
    displayName: user.name,
    givenName: user.givenName ?? '',
    surname: user.surname ?? '',
    jobTitle: user.jobTitle ?? '',
    department: user.department ?? '',
    officeLocation: user.officeLocation ?? '',
    companyName: user.companyName ?? '',
    employeeId: user.employeeId ?? '',
    employeeType: user.employeeType ?? '',
    mobilePhone: user.mobilePhone ?? '',
    businessPhones: (user.businessPhones ?? []).join(', '),
    location: user.location ?? '',
    preferredLanguage: user.preferredLanguage ?? '',
    streetAddress: user.streetAddress ?? '',
    city: user.city ?? '',
    state: user.state ?? '',
    postalCode: user.postalCode ?? '',
    country: user.country ?? '',
  })

  useEffect(() => {
    setForm({
      displayName: user.name,
      givenName: user.givenName ?? '',
      surname: user.surname ?? '',
      jobTitle: user.jobTitle ?? '',
      department: user.department ?? '',
      officeLocation: user.officeLocation ?? '',
      companyName: user.companyName ?? '',
      employeeId: user.employeeId ?? '',
      employeeType: user.employeeType ?? '',
      mobilePhone: user.mobilePhone ?? '',
      businessPhones: (user.businessPhones ?? []).join(', '),
      location: user.location ?? '',
      preferredLanguage: user.preferredLanguage ?? '',
      streetAddress: user.streetAddress ?? '',
      city: user.city ?? '',
      state: user.state ?? '',
      postalCode: user.postalCode ?? '',
      country: user.country ?? '',
    })
  }, [user.id])

  const update = (field: keyof typeof form) => (event: ChangeEvent<HTMLInputElement>) => {
    setForm((current) => ({ ...current, [field]: event.target.value }))
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setBusy(true)
    try {
      await onSave({
        displayName: form.displayName,
        givenName: form.givenName,
        surname: form.surname,
        jobTitle: form.jobTitle,
        department: form.department,
        officeLocation: form.officeLocation,
        companyName: form.companyName,
        employeeId: form.employeeId,
        employeeType: form.employeeType,
        mobilePhone: form.mobilePhone,
        businessPhones: form.businessPhones.split(',').map((value) => value.trim()).filter(Boolean),
        location: form.location,
        preferredLanguage: form.preferredLanguage,
        streetAddress: form.streetAddress,
        city: form.city,
        state: form.state,
        postalCode: form.postalCode,
        country: form.country,
      })
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="drawer-section" onSubmit={submit}>
      <div className="drawer-subhead">
        <strong>Profile details</strong>
        <span className="muted">Changes are applied through Microsoft Graph</span>
      </div>
      <div className="form-grid">
        <label className="field field-full"><span>Display name</span><input value={form.displayName} onChange={update('displayName')} required disabled={!canWrite || busy} /></label>
        <label className="field"><span>First name</span><input value={form.givenName} onChange={update('givenName')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Last name</span><input value={form.surname} onChange={update('surname')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Job title</span><input value={form.jobTitle} onChange={update('jobTitle')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Department</span><input value={form.department} onChange={update('department')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Office</span><input value={form.officeLocation} onChange={update('officeLocation')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Company</span><input value={form.companyName} onChange={update('companyName')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Employee ID</span><input value={form.employeeId} onChange={update('employeeId')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Employee type</span><input value={form.employeeType} onChange={update('employeeType')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Mobile phone</span><input value={form.mobilePhone} onChange={update('mobilePhone')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Business phones</span><input value={form.businessPhones} onChange={update('businessPhones')} placeholder="Comma separated" disabled={!canWrite || busy} /></label>
        <label className="field"><span>Usage location</span><input value={form.location} onChange={update('location')} maxLength={2} placeholder="US" disabled={!canWrite || busy} /></label>
        <label className="field"><span>Preferred language</span><input value={form.preferredLanguage} onChange={update('preferredLanguage')} placeholder="en-US" disabled={!canWrite || busy} /></label>
        <label className="field field-full"><span>Street address</span><input value={form.streetAddress} onChange={update('streetAddress')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>City</span><input value={form.city} onChange={update('city')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>State</span><input value={form.state} onChange={update('state')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Postal code</span><input value={form.postalCode} onChange={update('postalCode')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Country</span><input value={form.country} onChange={update('country')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>UPN</span><input value={user.upn} readOnly /></label>
        <label className="field"><span>Mail</span><input value={user.mail ?? ''} readOnly placeholder="Not returned by Graph" /></label>
        <label className="field"><span>User type</span><input value={user.userType ?? ''} readOnly /></label>
      </div>
      <p className="field-help">UPN and mail are read-only here. Usage location must be a two-letter country code. Profile changes are audited.</p>
      <div className="drawer-actions">
        <button className="btn btn-primary btn-sm" type="submit" disabled={!canWrite || busy}>{busy ? 'Saving…' : 'Save profile'}</button>
      </div>
    </form>
  )
}

function UserRoleEditor({
  user,
  busy,
  roleOptions,
  canWrite,
  onChange,
}: {
  user: User
  busy: boolean
  roleOptions: string[]
  canWrite: boolean
  onChange: (role: string) => Promise<boolean>
}) {
  const roleChoices = user.role !== '—' && !user.role.includes(',') && !roleOptions.includes(user.role)
    ? [...roleOptions, user.role]
    : roleOptions
  const known = user.role === '—' || roleChoices.includes(user.role)
  const current = known ? user.role : ''
  const [selected, setSelected] = useState(current)

  useEffect(() => {
    setSelected(known ? user.role : '')
  }, [user.id, user.role, known])

  return (
    <div className="drawer-section">
      <div className="role-card">
        <div><span>Assigned role</span><strong>{user.role === '—' ? 'No administrator role' : user.role}</strong></div>
      </div>
      <label className="field field-full">
        <span>Set administrator role</span>
        <select value={selected} onChange={(event) => setSelected(event.target.value)} disabled={busy}>
          {!known ? <option value="" disabled>Multiple roles assigned</option> : null}
          <option value="—">No administrator role</option>
          {roleChoices.map((role) => <option key={role} value={role}>{role}</option>)}
        </select>
      </label>
      <div className="app-card-actions">
        <button
          className="btn btn-secondary btn-sm"
          disabled={!canWrite || busy || !selected || selected === user.role}
          onClick={() => void onChange(selected)}
        >
          <UserCog size={14} /> {busy ? 'Applying…' : 'Apply role'}
        </button>
        <button
          className="btn btn-danger btn-sm"
          disabled={!canWrite || busy || user.role === '—'}
          onClick={() => void onChange('—')}
        >
          Remove all roles
        </button>
      </div>
      <p className="drawer-hint">Changing a role removes the user's configured administrator roles first, then assigns the selected one. This is recorded in the audit log.</p>
    </div>
  )
}

function UserLicenseEditor({
  user,
  options,
  busy,
  canWrite,
  onChange,
}: {
  user: User
  options: Array<{ id: string; name: string }>
  busy: boolean
  canWrite: boolean
  onChange: (user: User, add: string[], remove: string[]) => Promise<boolean>
}) {
  const assignedIds = user.licenseIds ?? []
  const assigned = user.licenses.map((name, index) => ({
    name,
    code: user.licenseCodes?.[index],
    id: assignedIds[index] ?? options.find((option) => option.name === name)?.id ?? '',
  }))
  const available = options.filter((option) => !assignedIds.includes(option.id) && !assigned.some((item) => item.id === option.id))
  const [selected, setSelected] = useState(available[0]?.id ?? '')

  useEffect(() => {
    if (!available.some((option) => option.id === selected)) setSelected(available[0]?.id ?? '')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [available.map((option) => option.id).join(','), selected])

  return (
    <div className="drawer-section">
      {assigned.length ? assigned.map((item) => (
        <div className="license-row" key={`${item.id}-${item.name}`}>
          <div><strong>{item.name}</strong><span>{item.code ? `${item.code} · ` : ''}Assigned · auto-renew</span></div>
          <button
            className="btn btn-ghost btn-sm"
            disabled={!canWrite || busy || !item.id}
            onClick={() => void onChange(user, [], [item.id])}
          >
            Remove
          </button>
        </div>
      )) : <div className="inline-empty">No licenses assigned.</div>}

      <div className="license-assign-row">
        <select className="select" value={selected} onChange={(event) => setSelected(event.target.value)} disabled={busy || !available.length}>
          {available.length ? available.map((option) => <option key={option.id} value={option.id}>{option.name}</option>) : <option value="">No available SKUs</option>}
        </select>
        <button className="btn btn-secondary btn-sm" disabled={!canWrite || busy || !selected} onClick={() => void onChange(user, [selected], [])}>
          <Mail size={14} /> {busy ? 'Assigning…' : 'Assign license'}
        </button>
      </div>
    </div>
  )
}

