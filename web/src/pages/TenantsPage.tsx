import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { ArrowUpRight, Building2, Plus, Search, ShieldAlert, ShieldCheck } from 'lucide-react'
import { pct } from '../lib/format'
import { useTenant } from '../lib/tenant'
import { useData } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { Badge, Card, HealthRing, PageHeader, ProgressBar } from '../components/ui'
import TenantFormDrawer from '../components/TenantFormDrawer'
import type { Tenant } from '../types'

type HealthFilter = 'all' | 'healthy' | 'warning' | 'critical'

export default function TenantsPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const { activateTenant } = useTenant()
  const { tenants: allTenants, source, error: dataError, refresh } = useData()
  const { user, canWrite } = useAuth()
  const { push } = useToast()
  const isDemo = user?.mode === 'demo'
  const [query, setQuery] = useState('')
  const [health, setHealth] = useState<HealthFilter>('all')
  const [statusFilter, setStatusFilter] = useState<'all' | 'Active' | 'Suspended' | 'Expired'>('all')
  const [formOpen, setFormOpen] = useState(false)
  const [formMode, setFormMode] = useState<'create' | 'edit'>('create')
  const [editingTenant, setEditingTenant] = useState<Tenant | undefined>(undefined)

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
    () => allTenants.filter((tenant) => {
      const matchesQuery = `${tenant.name} ${tenant.domain} ${tenant.tenantId}`.toLowerCase().includes(query.toLowerCase())
      const matchesHealth = health === 'all' || tenant.healthTone === health
      const matchesStatus = statusFilter === 'all' || tenant.status === statusFilter
      return matchesQuery && matchesHealth && matchesStatus
    }),
    [query, health, statusFilter, allTenants],
  )

  const counts = {
    healthy: allTenants.filter((tenant) => tenant.healthTone === 'healthy').length,
    warning: allTenants.filter((tenant) => tenant.healthTone === 'warning').length,
    critical: allTenants.filter((tenant) => tenant.healthTone === 'critical').length,
  }

  return (
    <>
      <PageHeader
        eyebrow="Tenants"
        title="Tenant portfolio"
        description="Monitor health, credentials, licenses, and domains across every connected Microsoft 365 tenant."
        actions={<button className="btn btn-primary btn-sm" onClick={() => { setFormMode('create'); setEditingTenant(undefined); setFormOpen(true) }} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Plus size={15} /> Add tenant</button>}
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
        <div className="summary-metric"><span>Source</span><strong>{source === 'mock' ? 'Mock' : isDemo ? 'Demo' : 'API'}</strong></div>
      </div>

      <Card>
        <div className="table-toolbar">
          <div className="search-box">
            <Search size={15} />
            <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search tenants, domains, or IDs..." />
          </div>
          <div className="toolbar-actions">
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
                <tr key={tenant.id} onClick={() => navigate(`/tenants/${tenant.id}`)} className="clickable-row">
                  <td>
                    <div className="entity-cell">
                      <span className="tenant-avatar" style={{ background: tenant.color }}>{tenant.initials}</span>
                      <div>
                        <strong>{tenant.name}</strong>
                        <span>{tenant.domain}</span>
                      </div>
                    </div>
                  </td>
                  <td>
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
                  </td>
                  <td><Badge tone={tenant.status === 'Active' ? 'success' : tenant.status === 'Suspended' ? 'warning' : 'neutral'} dot>{tenant.status}</Badge></td>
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
                      <button
                        className="btn btn-ghost btn-xs"
                        disabled={!canWrite}
                        onClick={(event) => {
                          event.stopPropagation()
                          setFormMode('edit')
                          setEditingTenant(tenant)
                          setFormOpen(true)
                        }}
                      >
                        Edit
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
            <strong>No tenants match these filters.</strong>
            <button className="btn btn-ghost btn-sm" onClick={() => { setQuery(''); setHealth('all'); setStatusFilter('all') }}>Clear filters</button>
          </div>
        ) : null}
      </Card>

      <div className="page-footnote">
        <Link to="/operations" className="text-link">View tenant sync history</Link>
        <span>·</span>
        <span>Health metrics refresh only when you run Sync or when a scheduled report runs. Secrets are masked until revealed with step-up authentication.</span>
      </div>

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
