import { useEffect, useState } from 'react'
import { CheckCircle2, Loader2, ShieldCheck } from 'lucide-react'
import { apiDelete, apiPatch, apiPost, IS_BACKEND } from '../api/client'
import type { Tenant } from '../types'
import { Drawer } from './ui'
import { useToast } from '../lib/toast'

interface FormState {
  name: string
  tenantId: string
  appId: string
  secretId: string
  domain: string
  adminEmail: string
  activate: boolean
}

const empty: FormState = {
  name: '',
  tenantId: '',
  appId: '',
  secretId: '',
  domain: '',
  adminEmail: '',
  activate: false,
}

export default function TenantFormDrawer({
  open,
  mode,
  tenant,
  onClose,
  onSaved,
  onDeleted,
}: {
  open: boolean
  mode: 'create' | 'edit'
  tenant?: Tenant
  onClose: () => void
  onSaved: (tenant: Tenant) => void | Promise<void>
  onDeleted?: () => void | Promise<void>
}) {
  const { push } = useToast()
  const [form, setForm] = useState<FormState>(empty)
  const [error, setError] = useState('')
  const [validated, setValidated] = useState('')
  const [busy, setBusy] = useState<'validate' | 'save' | null>(null)

  useEffect(() => {
    if (!open) return
    setError('')
    setValidated('')
    setForm(mode === 'edit' && tenant ? {
      name: tenant.name,
      tenantId: tenant.tenantId,
      appId: tenant.appId ?? '',
      secretId: '',
      domain: tenant.domain,
      adminEmail: tenant.adminEmail ?? '',
      activate: false,
    } : empty)
  }, [open, mode, tenant])

  const set = (key: keyof FormState, value: string | boolean) => {
    setForm((current) => ({ ...current, [key]: value }))
    setValidated('')
  }

  const validate = async () => {
    if (!IS_BACKEND) {
      setError('Tenant onboarding requires the backend build.')
      return
    }
    if (!form.tenantId.trim() || !form.appId.trim()) {
      setError('Tenant ID and Application ID are required.')
      return
    }
    if (mode === 'create' && !form.secretId.trim()) {
      setError('Client secret is required for a new tenant.')
      return
    }
    setBusy('validate')
    setError('')
    try {
      const path = mode === 'edit' && !form.secretId.trim()
        ? `/tenants/${tenant?.id}/validate`
        : '/tenants/validate'
      const result = await apiPost<{ data: { displayName: string; primaryDomain: string } }>(path, {
        tenantId: form.tenantId,
        appId: form.appId,
        secretId: form.secretId,
      })
      // Validation is authoritative for the tenant's primary domain. This also
      // replaces the old tenantId-based fallback shown for unsynced imports.
      setForm((current) => ({ ...current, domain: result.data.primaryDomain }))
      setValidated(`${result.data.displayName} · ${result.data.primaryDomain}`)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to validate the tenant credentials.')
    } finally {
      setBusy(null)
    }
  }

  const save = async () => {
    if (!IS_BACKEND) {
      setError('Tenant onboarding requires the backend build.')
      return
    }
    if (!form.name.trim() || !form.tenantId.trim() || !form.appId.trim()) {
      setError('Name, Tenant ID, and Application ID are required.')
      return
    }
    if (mode === 'create' && !form.secretId.trim()) {
      setError('Client secret is required for a new tenant.')
      return
    }
    setBusy('save')
    setError('')
    try {
      const payload = {
        name: form.name,
        tenantId: form.tenantId,
        appId: form.appId,
        secretId: form.secretId,
        domain: form.domain,
        adminEmail: form.adminEmail,
        activate: form.activate,
      }
      const result = mode === 'create'
        ? await apiPost<{ data: Tenant }>('/tenants', payload)
        : await apiPatch<{ data: Tenant }>(`/tenants/${tenant?.id}`, payload)
      push({ title: mode === 'create' ? 'Tenant added' : 'Tenant updated', detail: result.data.name })
      await onSaved(result.data)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to save the tenant.')
    } finally {
      setBusy(null)
    }
  }

  return (
    <Drawer
      open={open}
      title={mode === 'create' ? 'Add Microsoft 365 tenant' : `Edit ${tenant?.name ?? 'tenant'}`}
      subtitle="Credentials are validated against Microsoft Graph before saving. Secrets are never returned by the API."
      onClose={onClose}
      width={520}
      footer={
        <>
          <button className="btn btn-secondary btn-sm" onClick={validate} disabled={busy !== null}>
            {busy === 'validate' ? <Loader2 size={14} className="spin" /> : <ShieldCheck size={14} />}
            Validate credentials
          </button>
          <div className="drawer-footer-spacer" />
          {mode === 'edit' ? (
            <button
              className="btn btn-ghost btn-sm text-danger"
              disabled={busy !== null}
              onClick={async () => {
                if (!tenant || !window.confirm(`Delete ${tenant.name}? This removes the tenant configuration and cached data.`)) return
                setBusy('save')
                try {
                  await apiDelete(`/tenants/${tenant.id}`)
                  push({ title: 'Tenant deleted', detail: tenant.name, tone: 'danger' })
                  await onDeleted?.()
                } catch (err) {
                  setError(err instanceof Error ? err.message : 'Unable to delete the tenant.')
                } finally {
                  setBusy(null)
                }
              }}
            >
              Delete
            </button>
          ) : null}
          <button className="btn btn-ghost btn-sm" onClick={onClose} disabled={busy !== null}>Cancel</button>
          <button className="btn btn-primary btn-sm" onClick={save} disabled={busy !== null}>
            {busy === 'save' ? <Loader2 size={14} className="spin" /> : null}
            {mode === 'create' ? 'Add tenant' : 'Save changes'}
          </button>
        </>
      }
    >
      <div className="form-grid">
        <label className="field field-full"><span>Tenant display name</span><input value={form.name} onChange={(event) => set('name', event.target.value)} placeholder="Contoso" /></label>
        <label className="field field-full"><span>Tenant ID</span><input value={form.tenantId} onChange={(event) => set('tenantId', event.target.value)} placeholder="00000000-0000-0000-0000-000000000000" /></label>
        <label className="field field-full"><span>Application (client) ID</span><input value={form.appId} onChange={(event) => set('appId', event.target.value)} placeholder="11111111-1111-1111-1111-111111111111" /></label>
        <label className="field field-full">
          <span>Client secret {mode === 'edit' ? '(leave blank to keep current)' : ''}</span>
          <input type="password" autoComplete="new-password" value={form.secretId} onChange={(event) => set('secretId', event.target.value)} placeholder={mode === 'edit' ? '••••••••' : 'Paste the app secret'} />
        </label>
        <label className="field"><span>Primary domain</span><input value={form.domain} onChange={(event) => set('domain', event.target.value)} placeholder="contoso.com" /></label>
        <label className="field"><span>Admin email (optional)</span><input value={form.adminEmail} onChange={(event) => set('adminEmail', event.target.value)} placeholder="admin@contoso.com" /></label>
        <label className="checkbox-field field-full">
          <input type="checkbox" checked={form.activate} onChange={(event) => set('activate', event.target.checked)} />
          Set as the active tenant after saving
        </label>
      </div>

      {validated ? <div className="form-success"><CheckCircle2 size={15} /> Credentials verified: {validated}</div> : null}
      {error ? <div className="form-error">{error}</div> : null}

      <div className="permission-guide">
        <div className="permission-guide-title">Required Microsoft Graph application permissions</div>
        <ul>
          <li><code>User.ReadWrite.All</code><span>Create, update, delete and license users.</span></li>
          <li><code>Directory.ReadWrite.All</code><span>Read directory objects, subscribed SKUs, service principals and OAuth grants.</span></li>
          <li><code>RoleManagement.ReadWrite.Directory</code><span>Read and change Entra ID directory role assignments.</span></li>
          <li><code>Domain.ReadWrite.All</code><span>Read, add, verify and remove tenant domains.</span></li>
          <li><code>Application.ReadWrite.All</code><span>Read app registrations, create applications and manage client secrets.</span></li>
          <li><code>Reports.Read.All</code><span>Read Exchange, OneDrive and SharePoint usage reports.</span></li>
          <li><code>Sites.FullControl.All</code><span>Read SharePoint site and drive permissions for health checks.</span></li>
          <li><code>AuditLog.Read.All</code><span>Optional: show last sign-in activity. Missing only makes that column unknown.</span></li>
        </ul>
        <p className="permission-guide-note">Grant these as application permissions and click “Grant admin consent”. Delegated permissions are not used by the background sync.</p>
      </div>
    </Drawer>
  )
}
