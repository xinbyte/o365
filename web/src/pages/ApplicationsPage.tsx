import { useState } from 'react'
import { CheckCircle2, Copy, KeyRound, Plus, RotateCw, Trash2 } from 'lucide-react'
import { ApplicationGlyph } from '../components/icons'
import { apiDelete, apiPost, IS_BACKEND } from '../api/client'
import { useTenant } from '../lib/tenant'
import { useTenantApplications } from '../lib/data'
import { useToast } from '../lib/toast'
import { useAuth } from '../lib/auth'
import { Badge, Card, Modal, PageHeader } from '../components/ui'

export function ApplicationsPage() {
  const { current } = useTenant()
  const { canWrite, isAdmin } = useAuth()
  const { applications, loading: applicationsLoading, error: applicationsError, refresh } = useTenantApplications(current.id)
  const { push } = useToast()
  const [secretApp, setSecretApp] = useState<(typeof applications)[number] | null>(null)
  const [secretName, setSecretName] = useState('')
  const [secretEnd, setSecretEnd] = useState('2099-12-31')
  const [newSecret, setNewSecret] = useState<{ secretText: string; displayName: string; endDateTime: string } | null>(null)
  const [secretBusy, setSecretBusy] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [createName, setCreateName] = useState('')
  const [createdApp, setCreatedApp] = useState<{ secretText: string; displayName: string; endDateTime: string; appId: string } | null>(null)
  const [createBusy, setCreateBusy] = useState(false)
  const [rotateBusy, setRotateBusy] = useState('')
  const [credentialsApp, setCredentialsApp] = useState<(typeof applications)[number] | null>(null)

  const secretLabel = (app: (typeof applications)[number]) => {
    if (app.secretKnown === false) return { tone: 'neutral' as const, text: 'Unknown' }
    if (app.secretKnown === true && (app.secretEndDate === null || app.secretEndDate === undefined)) return { tone: 'danger' as const, text: 'No secret' }
    if (app.secretDays < 0) return { tone: 'danger' as const, text: `${Math.abs(app.secretDays)}d expired` }
    if (app.secretEndDate && app.secretDays > 365) return { tone: 'neutral' as const, text: app.secretEndDate.slice(0, 10) }
    return { tone: app.secretDays < 30 ? 'warning' as const : 'success' as const, text: `${app.secretDays} days` }
  }

  const validate = async () => {
    if (!IS_BACKEND) return
    try {
      const result = await apiPost<{ data: { displayName: string; primaryDomain: string } }>(`/tenants/${current.id}/validate`)
      push({ title: 'Credentials valid', detail: `${result.data.displayName} · ${result.data.primaryDomain}` })
      await refresh()
    } catch (err) {
      push({ title: 'Validation failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    }
  }

  const openAddSecret = (app: (typeof applications)[number]) => {
    setSecretApp(app)
    setSecretName(`o365-${app.name}-${new Date().toISOString().slice(0, 10)}`)
    setSecretEnd('2099-12-31')
    setNewSecret(null)
  }

  const closeAddSecret = () => {
    setSecretApp(null)
    setNewSecret(null)
    setSecretName('')
  }

  const addSecret = async () => {
    if (!secretApp || !IS_BACKEND || !secretEnd) return
    setSecretBusy(true)
    try {
      const result = await apiPost<{ data: { secretText: string; displayName: string; endDateTime: string } }>(
        `/tenants/${current.id}/applications/${secretApp.appId}/add-secret`,
        { displayName: secretName, endDateTime: `${secretEnd}T00:00:00Z` },
      )
      setNewSecret(result.data)
      push({ title: 'Client secret added', detail: 'Copy it now; it will not be shown again.' })
      await refresh()
    } catch (err) {
      push({ title: 'Add secret failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setSecretBusy(false)
    }
  }

  const copySecret = async () => {
    if (!newSecret) return
    try {
      await navigator.clipboard.writeText(newSecret.secretText)
      push({ title: 'Secret copied', detail: 'Store it in your secret manager immediately.' })
    } catch {
      push({ title: 'Copy failed', detail: 'Select and copy the value manually.', tone: 'danger' })
    }
  }

  const createApplication = async () => {
    if (!IS_BACKEND || !createName.trim()) return
    setCreateBusy(true)
    try {
      const result = await apiPost<{ data: { secretText: string; displayName: string; endDateTime: string; appId: string } }>(
        `/tenants/${current.id}/applications`,
        { displayName: createName.trim() },
      )
      setCreatedApp(result.data)
      push({ title: 'Application created', detail: 'Copy the initial secret now; it will not be shown again.' })
      await refresh()
    } catch (err) {
      push({ title: 'Create application failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setCreateBusy(false)
    }
  }

  const closeCreate = () => {
    setCreateOpen(false)
    setCreatedApp(null)
    setCreateName('')
  }

  const copyCreatedSecret = async () => {
    if (!createdApp) return
    try {
      await navigator.clipboard.writeText(createdApp.secretText)
      push({ title: 'Secret copied', detail: 'Store it in your secret manager immediately.' })
    } catch {
      push({ title: 'Copy failed', detail: 'Select and copy the value manually.', tone: 'danger' })
    }
  }

  const deleteApplication = async (app: (typeof applications)[number]) => {
    if (!IS_BACKEND || app.configuredApp) return
    if (!window.confirm(`Delete application ${app.name}? This cannot be undone.`)) return
    try {
      await apiDelete(`/tenants/${current.id}/applications/${app.appId}`)
      push({ title: 'Application deleted', detail: app.name, tone: 'danger' })
      setCredentialsApp(null)
      await refresh()
    } catch (err) {
      push({ title: 'Delete application failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    }
  }

  const deleteCredential = async (app: (typeof applications)[number], keyId: string) => {
    if (!IS_BACKEND || app.configuredApp) return
    if (!window.confirm('Delete this client secret? Any integration using it will stop working.')) return
    try {
      await apiDelete(`/tenants/${current.id}/applications/${app.appId}/secrets/${keyId}`)
      push({ title: 'Credential deleted', detail: keyId, tone: 'danger' })
      setCredentialsApp(null)
      await refresh()
    } catch (err) {
      push({ title: 'Delete credential failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    }
  }

  const rotate = async (app: (typeof applications)[number]) => {
    if (!IS_BACKEND || rotateBusy) return
    if (!window.confirm(`Rotate a new client secret for ${app.name}? The new secret will replace the stored tenant credential.`)) return
    setRotateBusy(app.appId)
    try {
      const result = await apiPost<{ data: { secretText: string; secretEndDate: string } }>(`/tenants/${current.id}/applications/${app.appId}/rotate-secret`)
      setSecretApp(app)
      setNewSecret({
        secretText: result.data.secretText,
        displayName: `Rotated secret for ${app.name}`,
        endDateTime: result.data.secretEndDate,
      })
      push({ title: 'Secret rotated', detail: 'Copy the new secret now.' })
      await refresh()
    } catch (err) {
      push({ title: 'Secret rotation failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setRotateBusy('')
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Applications"
        title="App registrations"
        description={`App registrations and credential state returned by Microsoft Graph for ${current.name}.`}
        actions={
          <>
            <a className="btn btn-secondary btn-sm" href="https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade" target="_blank" rel="noreferrer">Open Entra</a>
            <button className="btn btn-primary btn-sm" onClick={() => setCreateOpen(true)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><Plus size={14} /> Create app</button>
          </>
        }
      />
      {applicationsLoading ? <div className="inline-empty">Loading applications…</div> : null}
      {!applicationsLoading && applicationsError ? <div className="inline-empty">{applicationsError}</div> : null}
      <div className="app-grid">
        {applications.map((app) => {
          const secret = secretLabel(app)
          return (
            <Card className="app-card app-card-lg" key={app.appId}>
              <div className="app-card-head">
                <div className="entity-cell">
                  <span className="icon-tile"><ApplicationGlyph size={16} /></span>
                  <div><strong>{app.name}</strong><span className="mono">{app.appId.slice(0, 13)}…</span></div>
                </div>
                <div className="chip-row">
                  {app.configuredApp ? <Badge tone="info">Configured</Badge> : null}
                  <Badge tone={secret.tone} dot>{secret.text}</Badge>
                </div>
              </div>
              <div className="app-card-metrics">
                <div><span>Required permissions</span><strong>{app.permissions}</strong></div>
                <div><span>Grant check</span><strong>{app.permissionsKnown === false ? 'Not checked' : `${app.grantedPermissions ?? 0}/${app.permissions}`}</strong></div>
                <div><span>Secrets</span><strong>{app.secretCount ?? 0}</strong></div>
              </div>
              <div className="permission-row">
                {app.permissionsKnown === false ? (
                  <span title={app.permissionCheckError}><Badge tone="neutral"><CheckCircle2 size={11} /> Permission diff unavailable</Badge></span>
                ) : app.missing ? (
                  <Badge tone="warning"><CheckCircle2 size={11} /> {app.missing} permission{app.missing === 1 ? '' : 's'} missing</Badge>
                ) : (
                  <Badge tone="success"><CheckCircle2 size={11} /> All required permissions</Badge>
                )}
              </div>
              <div className="app-card-actions">
                {app.configuredApp ? <button className="btn btn-secondary btn-sm" onClick={validate} disabled={!canWrite} title={canWrite ? "Validate the stored tenant credentials, not this application's permissions" : 'Read-only role'}><RotateCw size={14} /> Validate tenant</button> : null}
                <button className="btn btn-secondary btn-sm" onClick={() => openAddSecret(app)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><Plus size={14} /> Add secret</button>
                <button className="btn btn-secondary btn-sm" onClick={() => void rotate(app)} disabled={!isAdmin || Boolean(rotateBusy)} title={isAdmin ? undefined : 'Administrator role required'}><KeyRound size={14} /> Rotate secret</button>
                <button className="btn btn-secondary btn-sm" onClick={() => setCredentialsApp(app)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><KeyRound size={14} /> Secrets</button>
                {!app.configuredApp ? <button className="btn btn-danger btn-sm" onClick={() => void deleteApplication(app)} disabled={!isAdmin} title={isAdmin ? 'Delete this application registration' : 'Administrator role required'}><Trash2 size={14} /> Delete app</button> : null}
              </div>
            </Card>
          )
        })}
      </div>
      {!applicationsLoading && !applicationsError && !applications.length ? <div className="inline-empty">No applications returned. Check the Application.Read.All permission for this tenant.</div> : null}

      <Modal
        open={Boolean(secretApp)}
        title={newSecret ? 'New client secret' : `Add secret to ${secretApp?.name ?? 'application'}`}
        onClose={closeAddSecret}
        footer={
          newSecret ? (
            <button className="btn btn-primary btn-sm" onClick={closeAddSecret}>Done</button>
          ) : (
            <>
              <button className="btn btn-secondary btn-sm" onClick={closeAddSecret} disabled={secretBusy}>Cancel</button>
              <button className="btn btn-primary btn-sm" onClick={addSecret} disabled={secretBusy || !secretName.trim() || !secretEnd}>
                {secretBusy ? 'Adding…' : 'Add secret'}
              </button>
            </>
          )
        }
      >
        {newSecret ? (
          <>
            <div className="danger-note">Copy this secret now. It will not be shown again and is not stored by O365 Admin.</div>
            <label className="field field-full">
              <span>Client secret value</span>
              <input className="mono" value={newSecret.secretText} readOnly onFocus={(event) => event.target.select()} />
            </label>
            <div className="app-card-actions">
              <button className="btn btn-secondary btn-sm" onClick={copySecret}><Copy size={14} /> Copy secret</button>
            </div>
            <p className="form-help">Name: {newSecret.displayName} · Expires: {newSecret.endDateTime}</p>
          </>
        ) : (
          <>
            <p className="modal-copy">Create an additional password credential without replacing the tenant's stored secret. The new secret can be used by another integration.</p>
            <label className="field field-full">
              <span>Secret name</span>
              <input value={secretName} onChange={(event) => setSecretName(event.target.value)} />
            </label>
            <label className="field field-full">
              <span>Expiry date</span>
              <input type="date" value={secretEnd} onChange={(event) => setSecretEnd(event.target.value)} />
            </label>
            <p className="form-help">Requires Application.ReadWrite.All. The secret value is returned once.</p>
          </>
        )}
      </Modal>

      <Modal
        open={createOpen}
        title={createdApp ? 'Application created' : 'Create application'}
        onClose={closeCreate}
        footer={
          createdApp ? (
            <button className="btn btn-primary btn-sm" onClick={closeCreate}>Done</button>
          ) : (
            <>
              <button className="btn btn-secondary btn-sm" onClick={closeCreate} disabled={createBusy}>Cancel</button>
              <button className="btn btn-primary btn-sm" onClick={createApplication} disabled={createBusy || !createName.trim()}>
                {createBusy ? 'Creating…' : 'Create application'}
              </button>
            </>
          )
        }
      >
        {createdApp ? (
          <>
            <div className="danger-note">Copy the initial client secret now. It will not be shown again.</div>
            <label className="field field-full"><span>Application ID</span><input className="mono" value={createdApp.appId} readOnly /></label>
            <label className="field field-full"><span>Client secret value</span><input className="mono" value={createdApp.secretText} readOnly onFocus={(event) => event.target.select()} /></label>
            <div className="app-card-actions"><button className="btn btn-secondary btn-sm" onClick={copyCreatedSecret}><Copy size={14} /> Copy secret</button></div>
            <p className="form-help">Expires: {createdApp.endDateTime}</p>
          </>
        ) : (
          <>
            <p className="modal-copy">Create a new application registration with one initial client secret. The secret is returned once.</p>
            <label className="field field-full"><span>Display name</span><input value={createName} onChange={(event) => setCreateName(event.target.value)} placeholder="My integration" autoFocus /></label>
            <p className="form-help">Requires Application.ReadWrite.All and step-up verification. The new app is not set as the tenant credential.</p>
          </>
        )}
      </Modal>

      <Modal
        open={Boolean(credentialsApp)}
        title={credentialsApp ? `Secrets for ${credentialsApp.name}` : 'Application secrets'}
        onClose={() => setCredentialsApp(null)}
        footer={<button className="btn btn-secondary btn-sm" onClick={() => setCredentialsApp(null)}>Close</button>}
      >
        {credentialsApp ? (
          <>
            {credentialsApp.configuredApp ? <div className="danger-note">This is the configured tenant application. Secret deletion is blocked here to avoid breaking the tenant connection; use Rotate secret instead.</div> : null}
            <div className="table-wrap">
              <table className="data-table">
                <thead><tr><th>Name</th><th>Key ID</th><th>Expires</th><th /></tr></thead>
                <tbody>
                  {(credentialsApp.credentials ?? []).map((credential) => (
                    <tr key={credential.keyId}>
                      <td>{credential.displayName || '—'}</td>
                      <td className="mono">{credential.keyId}</td>
                      <td>{credential.endDateTime || '—'}</td>
                      <td>
                        <button className="btn btn-ghost btn-xs text-danger" disabled={credentialsApp.configuredApp} onClick={() => void deleteCredential(credentialsApp, credential.keyId)}><Trash2 size={13} /> Delete</button>
                      </td>
                    </tr>
                  ))}
                  {!credentialsApp.credentials?.length ? <tr><td colSpan={4}><div className="inline-empty">No password credentials returned.</div></td></tr> : null}
                </tbody>
              </table>
            </div>
          </>
        ) : null}
      </Modal>
    </>
  )
}

