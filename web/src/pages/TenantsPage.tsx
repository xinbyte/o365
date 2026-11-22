import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { Archive, ArrowUpRight, Building2, Plus, Search, ShieldAlert, ShieldCheck, Undo2, Upload } from 'lucide-react'
import { apiPost, apiUpload } from '../api/client'
import { pct } from '../lib/format'
import { useLanguage } from '../lib/i18n'
import { useTenant } from '../lib/tenant'
import { useData } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { Badge, Card, HealthRing, Modal, PageHeader, ProgressBar } from '../components/ui'
import TenantFormDrawer from '../components/TenantFormDrawer'
import type { Tenant, V1ImportPreview, V1ImportResult } from '../types'

type HealthFilter = 'all' | 'healthy' | 'warning' | 'critical'

export default function TenantsPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const { activateTenant } = useTenant()
  const { tenants: allTenants, archivedTenants, source, error: dataError, refresh } = useData()
  const { canWrite, isAdmin } = useAuth()
  const { t } = useLanguage()
  const { push } = useToast()
  const [query, setQuery] = useState('')
  const [scope, setScope] = useState<'active' | 'archived'>('active')
  const [health, setHealth] = useState<HealthFilter>('all')
  const [statusFilter, setStatusFilter] = useState<'all' | 'Active' | 'Suspended' | 'Expired'>('all')
  const [formOpen, setFormOpen] = useState(false)
  const [formMode, setFormMode] = useState<'create' | 'edit'>('create')
  const [editingTenant, setEditingTenant] = useState<Tenant | undefined>(undefined)
  const [importOpen, setImportOpen] = useState(false)
  const [importFile, setImportFile] = useState<File | null>(null)
  const [importPreview, setImportPreview] = useState<V1ImportPreview | null>(null)
  const [importError, setImportError] = useState('')
  const [importBusy, setImportBusy] = useState<'preview' | 'apply' | null>(null)

  useEffect(() => {
    if (searchParams.get('create') !== '1') return
    setFormMode('create')
    setEditingTenant(undefined)
    setFormOpen(true)
    const next = new URLSearchParams(searchParams)
    next.delete('create')
    setSearchParams(next, { replace: true })
  }, [searchParams, setSearchParams])

  const filtered = useMemo(
    () => (scope === 'archived' ? archivedTenants : allTenants).filter((tenant) => {
      const matchesQuery = `${tenant.name} ${tenant.domain} ${tenant.tenantId}`.toLowerCase().includes(query.toLowerCase())
      const matchesHealth = health === 'all' || tenant.healthTone === health
      const matchesStatus = statusFilter === 'all' || tenant.status === statusFilter
      return matchesQuery && matchesHealth && matchesStatus
    }),
    [query, health, statusFilter, scope, allTenants, archivedTenants],
  )

  const counts = {
    healthy: allTenants.filter((tenant) => tenant.healthTone === 'healthy').length,
    warning: allTenants.filter((tenant) => tenant.healthTone === 'warning').length,
    critical: allTenants.filter((tenant) => tenant.healthTone === 'critical').length,
  }

  const archiveTenant = async (tenant: Tenant) => {
    if (!window.confirm(t('Archive {name}? It will be hidden from the dashboard, tenant switcher, and bulk sync. You can restore it later.', { name: tenant.name }))) return
    try {
      await apiPost(`/tenants/${tenant.id}/archive`, {})
      await refresh()
      push({ title: t('Tenant archived'), detail: tenant.name })
    } catch (err) {
      push({ title: t('Archive failed'), detail: err instanceof Error ? err.message : t('The backend rejected the request.'), tone: 'danger' })
    }
  }

  const unarchiveTenant = async (tenant: Tenant) => {
    try {
      await apiPost(`/tenants/${tenant.id}/unarchive`, {})
      await refresh()
      push({ title: t('Tenant restored from archive'), detail: tenant.name })
    } catch (err) {
      push({ title: t('Unarchive failed'), detail: err instanceof Error ? err.message : t('The backend rejected the request.'), tone: 'danger' })
    }
  }

  const openImport = () => {
    setImportFile(null)
    setImportPreview(null)
    setImportError('')
    setImportOpen(true)
  }

  const closeImport = () => {
    if (importBusy) return
    setImportOpen(false)
  }

  const selectImportFile = (file: File | null) => {
    setImportFile(file)
    setImportPreview(null)
    setImportError('')
  }

  const previewImport = async () => {
    if (!importFile) return
    setImportBusy('preview')
    setImportError('')
    try {
      const form = new FormData()
      form.append('file', importFile)
      const result = await apiUpload<{ data: V1ImportPreview }>('/tenants/import/v1/preview', form)
      setImportPreview(result.data)
    } catch (err) {
      setImportError(err instanceof Error ? err.message : t('Unable to read the v1 export.'))
    } finally {
      setImportBusy(null)
    }
  }

  const applyImport = async () => {
    if (!importFile || !importPreview?.ready) return
    setImportBusy('apply')
    setImportError('')
    try {
      const form = new FormData()
      form.append('file', importFile)
      const result = await apiUpload<{ data: V1ImportResult }>('/tenants/import/v1', form)
      await refresh()
      push({
        title: t('O365 v1 import completed'),
        detail: t('Import result: {created} created, {skipped} skipped, {invalid} invalid.', {
          created: result.data.created,
          skipped: result.data.skipped,
          invalid: result.data.invalid,
        }),
      })
      setImportOpen(false)
      setImportFile(null)
      setImportPreview(null)
    } catch (err) {
      setImportError(err instanceof Error ? err.message : t('The import was rejected.'))
    } finally {
      setImportBusy(null)
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Tenants"
        title="Tenant portfolio"
        description="Monitor health, credentials, licenses, and domains across every connected Microsoft 365 tenant."
        actions={(
          <>
            <button className="btn btn-secondary btn-sm" onClick={openImport} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}>
              <Upload size={15} /> Import v1
            </button>
            <button className="btn btn-primary btn-sm" onClick={() => { setFormMode('create'); setEditingTenant(undefined); setFormOpen(true) }} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Plus size={15} /> Add tenant</button>
          </>
        )}
      />

      {dataError ? <div className="inline-empty">{dataError}</div> : null}

      <div className="summary-strip">
        <button className={`summary-pill ${health === 'healthy' ? 'active' : ''}`} onClick={() => setHealth(health === 'healthy' ? 'all' : 'healthy')}>
          <span className="summary-dot healthy" />
          <span><strong>{counts.healthy}</strong> Healthy</span>
          <ShieldCheck size={15} />
        </button>
        <button className={`summary-pill ${health === 'warning' ? 'active' : ''}`} onClick={() => setHealth(health === 'warning' ? 'all' : 'warning')}>
          <span className="summary-dot warning" />
          <span><strong>{counts.warning}</strong> Warning</span>
          <ShieldAlert size={15} />
        </button>
        <button className={`summary-pill ${health === 'critical' ? 'active' : ''}`} onClick={() => setHealth(health === 'critical' ? 'all' : 'critical')}>
          <span className="summary-dot critical" />
          <span><strong>{counts.critical}</strong> Critical</span>
          <ShieldAlert size={15} />
        </button>
        <div className="summary-spacer" />
        <div className="summary-metric"><span>Portfolio users</span><strong>{allTenants.reduce((sum, tenant) => sum + tenant.users, 0).toLocaleString()}</strong></div>
        <div className="summary-metric"><span>License utilization</span><strong>{pct(allTenants.reduce((sum, tenant) => sum + tenant.licenseUsed, 0), allTenants.reduce((sum, tenant) => sum + tenant.licenseTotal, 0))}%</strong></div>
        <div className="summary-metric"><span>Source</span><strong>{source === 'mock' ? 'Mock' : 'API'}</strong></div>
      </div>

      <Card>
        <div className="table-toolbar">
          <div className="search-box">
            <Search size={15} />
            <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder={scope === 'archived' ? 'Search archived tenants...' : 'Search tenants, domains, or IDs...'} />
          </div>
          <div className="toolbar-actions">
            <select className="select" value={scope} onChange={(event) => setScope(event.target.value as typeof scope)} aria-label="Tenant scope">
              <option value="active">Active tenants</option>
              <option value="archived">Archived tenants</option>
            </select>
            <select className="select" value={statusFilter} onChange={(event) => setStatusFilter(event.target.value as typeof statusFilter)} aria-label="Tenant status">
              <option value="all">All statuses</option>
              <option value="Active">Active</option>
              <option value="Suspended">Suspended</option>
              <option value="Expired">Expired</option>
            </select>
            <span className="toolbar-count">{filtered.length} tenants</span>
          </div>
        </div>

        <div className="table-wrap">
          <table className="data-table tenant-table">
            <thead>
              <tr>
                <th>Tenant</th>
                <th>Health</th>
                <th>Status</th>
                <th className="num">Users</th>
                <th className="num">Admins</th>
                <th>License utilization</th>
                <th>Domains</th>
                <th>Secret</th>
                <th>Last sync</th>
                <th aria-label="Actions" />
              </tr>
            </thead>
            <tbody>
              {filtered.map((tenant) => (
                <tr key={tenant.id} onClick={tenant.archived ? undefined : () => navigate(`/tenants/${tenant.id}`)} className={tenant.archived ? undefined : 'clickable-row'}>
                  <td>
                    <div className="entity-cell">
                      <span className="tenant-avatar" style={{ background: tenant.color }}>{tenant.initials}</span>
                      <div>
                        <strong>{tenant.name}</strong>
                        {tenant.archived ? <Badge tone="neutral">Archived</Badge> : null}
                        <span>{tenant.domain}</span>
                      </div>
                    </div>
                  </td>
                  <td>
                    {tenant.archived ? <div className="inline-empty">Archived — excluded from monitoring</div> : (
                      <div className="health-cell">
                        {tenant.metricsAvailable === false ? <span className="muted">—</span> : <HealthRing score={tenant.health} size={38} />}
                        <div>
                          {tenant.metricsAvailable === false ? (
                            <Badge tone="neutral" dot>Not synced</Badge>
                          ) : (
                            <Badge tone={tenant.healthTone === 'healthy' ? 'success' : tenant.healthTone === 'warning' ? 'warning' : 'danger'} dot>
                              {tenant.healthTone === 'healthy' ? 'Healthy' : tenant.healthTone === 'warning' ? 'Warning' : 'Critical'}
                            </Badge>
                          )}
                          <span className="cell-sub">{tenant.metricsAvailable === false ? 'Run sync to collect metrics' : tenant.tags.find((tag) => tag !== 'Healthy') ?? 'All checks passed'}</span>
                        </div>
                      </div>
                    )}
                  </td>
                  <td>{tenant.archived ? <Badge tone="neutral" dot>Archived</Badge> : <Badge tone={tenant.status === 'Active' ? 'success' : tenant.status === 'Suspended' ? 'warning' : 'neutral'} dot>{tenant.status}</Badge>}</td>
                  <td className="num">{tenant.users.toLocaleString()}</td>
                  <td className="num">{tenant.admins}</td>
                  <td>
                    <div className="util-cell">
                      <ProgressBar value={pct(tenant.licenseUsed, tenant.licenseTotal)} tone={pct(tenant.licenseUsed, tenant.licenseTotal) > 90 ? 'danger' : 'brand'} />
                      <span>{pct(tenant.licenseUsed, tenant.licenseTotal)}%</span>
                    </div>
                  </td>
                  <td>{tenant.domainsVerified}/{tenant.domainsTotal}</td>
                  <td>
                    {tenant.metricsAvailable === false ? <span className="muted">—</span> : tenant.secretKnown === false ? (
                      <Badge tone="neutral">Unknown</Badge>
                    ) : tenant.secretEndDate === null || tenant.secretEndDate === undefined ? (
                      <Badge tone="danger">No secret</Badge>
                    ) : (
                      <Badge tone={tenant.secretDays < 0 ? 'danger' : tenant.secretDays < 30 ? 'warning' : 'neutral'}>
                        {tenant.secretDays < 0 ? `${Math.abs(tenant.secretDays)}d expired` : tenant.secretDays > 365 ? tenant.secretEndDate.slice(0, 10) : `${tenant.secretDays}d`}
                      </Badge>
                    )}
                  </td>
                  <td className="muted">{tenant.lastSync}</td>
                  <td>
                    <div className="row-actions">
                      {tenant.archived ? (
                        <button className="btn btn-ghost btn-xs" disabled={!canWrite} onClick={(event) => { event.stopPropagation(); void unarchiveTenant(tenant) }}>
                          <Undo2 size={13} /> Unarchive
                        </button>
                      ) : (
                        <>
                          <button
                            className="btn btn-ghost btn-xs"
                            disabled={!isAdmin}
                            title={isAdmin ? undefined : 'Administrator role required'}
                            onClick={(event) => {
                              event.stopPropagation()
                              setFormMode('edit')
                              setEditingTenant(tenant)
                              setFormOpen(true)
                            }}
                          >
                            Edit
                          </button>
                          <button className="btn btn-ghost btn-xs" disabled={!canWrite || allTenants.length <= 1} title={allTenants.length <= 1 ? t('At least one active tenant is required') : undefined} onClick={(event) => { event.stopPropagation(); void archiveTenant(tenant) }}>
                            <Archive size={13} /> Archive
                          </button>
                          <button
                            className="btn btn-ghost btn-xs"
                            disabled={!canWrite}
                            onClick={async (event) => {
                              event.stopPropagation()
                              try {
                                await activateTenant(tenant.id)
                                navigate(`/t/${tenant.id}/users`)
                              } catch (err) {
                                push({ title: 'Tenant switch failed', detail: err instanceof Error ? err.message : 'The backend rejected the activation.', tone: 'danger' })
                              }
                            }}
                          >
                            Switch <ArrowUpRight size={13} />
                          </button>
                        </>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {!filtered.length ? (
          <div className="table-empty">
            <Building2 size={22} />
            <strong>{scope === 'archived' ? 'No archived tenants.' : 'No tenants match these filters.'}</strong>
            <button className="btn btn-ghost btn-sm" onClick={() => { setQuery(''); setHealth('all'); setStatusFilter('all') }}>Clear filters</button>
          </div>
        ) : null}
      </Card>

      <div className="page-footnote">
        <Link to="/operations" className="text-link">View tenant sync history</Link>
        <span>·</span>
        <span>Health metrics refresh only when you run Sync or when a scheduled report runs. Secrets are masked until revealed with step-up authentication.</span>
      </div>

      <Modal
        open={importOpen}
        title="Import from O365 v1"
        onClose={closeImport}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={closeImport} disabled={Boolean(importBusy)}>Cancel</button>
            {importPreview ? (
              <button className="btn btn-primary btn-sm" onClick={() => void applyImport()} disabled={Boolean(importBusy) || !importPreview.ready} title={importPreview.ready ? undefined : 'No importable rows'}>
                {importBusy === 'apply' ? t('Importing…') : t('Import {count} tenants', { count: importPreview.ready })}
              </button>
            ) : (
              <button className="btn btn-primary btn-sm" onClick={() => void previewImport()} disabled={Boolean(importBusy) || !importFile}>
                {importBusy === 'preview' ? t('Reading…') : t('Preview CSV')}
              </button>
            )}
          </>
        }
      >
        <p className="modal-copy">
          Upload <span className="mono">export_app_info.csv</span> from O365 v1 (Configuration → Export apps). Only tenant and application credentials are migrated. The v1 tenant password is ignored; existing tenant IDs are skipped. Secrets are encrypted at rest and are never shown here.
        </p>
        <label className="field field-full">
          <span>O365 v1 CSV file</span>
          <input
            type="file"
            accept=".csv,text/csv,application/vnd.ms-excel"
            onChange={(event) => selectImportFile(event.target.files?.[0] ?? null)}
            disabled={Boolean(importBusy)}
          />
        </label>
        {importError ? <div className="login-error">{importError}</div> : null}
        {importPreview ? (
          <>
            <div className="summary-strip">
              <div className="summary-metric"><span>Encoding</span><strong>{importPreview.encoding}</strong></div>
              <div className="summary-metric"><span>Ready</span><strong>{importPreview.ready}</strong></div>
              <div className="summary-metric"><span>Duplicate</span><strong>{importPreview.duplicate}</strong></div>
              <div className="summary-metric"><span>Invalid</span><strong>{importPreview.invalid}</strong></div>
            </div>
            <div className="table-wrap">
              <table className="data-table">
                <thead><tr><th>Line</th><th>Status</th><th>Tenant</th><th>App ID</th><th>Remarks</th><th>Message</th></tr></thead>
                <tbody>
                  {importPreview.details.map((row) => (
                    <tr key={`${row.line}-${row.tenantId}`}>
                      <td>{row.line}</td>
                      <td><Badge tone={row.status === 'ready' ? 'success' : row.status === 'duplicate' ? 'warning' : 'danger'}>{row.status}</Badge></td>
                      <td className="mono">{row.tenantId || '—'}</td>
                      <td className="mono">{row.appId || '—'}</td>
                      <td>{row.remarks || '—'}</td>
                      <td className="muted">{row.message || '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {importPreview.detailsTruncated ? <p className="form-help">Preview is limited to the first 200 rows; import still processes the full file.</p> : null}
            <p className="form-help">Import requires a recent password verification. After import, run Sync on each imported tenant to collect metrics.</p>
          </>
        ) : null}
      </Modal>

      <TenantFormDrawer
        open={formOpen}
        mode={formMode}
        tenant={editingTenant}
        onClose={() => setFormOpen(false)}
        onSaved={async (saved) => {
          await refresh()
          setFormOpen(false)
          if (formMode === 'create') navigate(`/tenants/${saved.id}`)
        }}
        onDeleted={async () => {
          await refresh()
          setFormOpen(false)
          navigate('/tenants')
        }}
      />
    </>
  )
}
