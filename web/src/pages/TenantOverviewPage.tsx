import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Archive, ArrowRight, Cloud, Copy, Download, HardDrive, KeyRound, Mail, Pencil, RotateCw, ShieldCheck, Users } from 'lucide-react'
import { bytes, pct } from '../lib/format'
import { useLanguage } from '../lib/i18n'
import { useTenant } from '../lib/tenant'
import { useAuditEvents, useData, useTenantApplications, useTenantDomains, useTenantHistory, useTenantLicenses, useTenantUsage, useTenantUsers } from '../lib/data'
import { API_BASE, apiPost, IS_BACKEND } from '../api/client'
import { useToast } from '../lib/toast'
import { useAuth } from '../lib/auth'
import { Avatar, Badge, Card, CardHeader, HealthRing, Modal, PageHeader, ProgressBar, Tabs } from '../components/ui'
import { ChartCard, LicenseLineChart } from '../components/charts'
import TenantFormDrawer from '../components/TenantFormDrawer'

type Tab = 'overview' | 'users' | 'licenses' | 'domains' | 'apps' | 'usage' | 'activity'

const factorDefinitions = [
  { key: 'admin', label: 'Administrator availability', weight: 25 },
  { key: 'secret', label: 'Secret expiry', weight: 20 },
  { key: 'spo', label: 'SharePoint availability', weight: 15 },
  { key: 'license', label: 'License utilization', weight: 15 },
  { key: 'domain', label: 'Domain verification', weight: 10 },
  { key: 'api', label: 'API & permission health', weight: 10 },
  { key: 'activity', label: 'Tenant activity', weight: 5 },
]

export default function TenantOverviewPage() {
  const { tenantId } = useParams()
  const navigate = useNavigate()
  const { setCurrentId, activateTenant } = useTenant()
  const { t } = useLanguage()
  const { push } = useToast()
  const { isAdmin, canWrite } = useAuth()
  const { tenants, refresh } = useData()
  const [tab, setTab] = useState<Tab>('overview')
  const [syncing, setSyncing] = useState(false)
  const [editOpen, setEditOpen] = useState(false)
  const [revealOpen, setRevealOpen] = useState(false)
  const [revealPassword, setRevealPassword] = useState('')
  const [revealedSecret, setRevealedSecret] = useState('')
  const [revealBusy, setRevealBusy] = useState(false)
  const tenant = tenants.find((item) => item.id === tenantId)
  const hasTenant = Boolean(tenant)
  const tenantUsersState = useTenantUsers(tenant?.id ?? 'none', { size: 6 }, hasTenant && (tab === 'overview' || tab === 'users'))
  const tenantDomainsState = useTenantDomains(tenant?.id ?? 'none', hasTenant && (tab === 'overview' || tab === 'domains'))
  const tenantLicensesState = useTenantLicenses(tenant?.id ?? 'none', hasTenant && (tab === 'overview' || tab === 'licenses'))
  const tenantAppsState = useTenantApplications(tenant?.id ?? 'none', hasTenant && (tab === 'overview' || tab === 'apps'))
  const tenantHistory = useTenantHistory(tenant?.id ?? 'none', 30)
  const tenantUsage = useTenantUsage(tenant?.id ?? 'none', tab === 'usage')
  const tenantUsers = tenantUsersState.users
  const tenantDomains = tenantDomainsState.domains
  const tenantLicenses = tenantLicensesState.licenses
  const tenantApps = tenantAppsState.applications
  const tenantTabError = tenantUsersState.error ?? tenantDomainsState.error ?? tenantLicensesState.error ?? tenantAppsState.error

  useEffect(() => {
    if (tenant) setCurrentId(tenant.id)
  }, [tenant?.id])

  const syncTenant = async () => {
    if (!tenant) return
    if (!IS_BACKEND) {
      push({ title: 'Mock mode', detail: 'Switch to the backend build to run a live Graph sync.', tone: 'info' })
      return
    }
    setSyncing(true)
    try {
      await apiPost(`/tenants/${tenant.id}/sync`)
      await refresh()
      push({ title: 'Tenant synced', detail: 'Live metrics and health score were refreshed from Microsoft Graph.' })
    } catch (err) {
      push({ title: 'Sync failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setSyncing(false)
    }
  }
  const { events: tenantActivity } = useAuditEvents({ tenantId: tenant?.id ?? 'none', size: 8 })

  if (!tenant) {
    return (
      <div className="empty-state">
        <h3>Tenant not found</h3>
        <p>The tenant may have been removed or you may not have access.</p>
        <Link to="/tenants" className="btn btn-primary btn-sm">Back to tenants</Link>
      </div>
    )
  }

  const licensePct = pct(tenant.licenseUsed, tenant.licenseTotal)
  const secretKnown = tenant.secretKnown !== false
  const secretConfigured = tenant.secretEndDate === undefined || tenant.secretEndDate !== null
  const factors = [
    { ...factorDefinitions[0], value: `${tenant.admins} active`, score: tenant.admins === 0 ? 0 : tenant.admins === 1 ? 12 : 25 },
    {
      ...factorDefinitions[1],
      value: !secretKnown ? 'Unknown — Application.Read.All may be missing' : !secretConfigured ? 'No client secret configured' : tenant.secretDays < 0 ? `Expired ${Math.abs(tenant.secretDays)}d ago` : tenant.secretDays > 365 ? `${tenant.secretEndDate?.slice(0, 10)} · ${tenant.secretDays} days left` : `${tenant.secretDays} days left`,
      score: !secretKnown ? 10 : !secretConfigured ? 0 : tenant.secretDays < 0 ? 0 : tenant.secretDays < 7 ? 6 : tenant.secretDays < 30 ? 14 : 20,
    },
    {
      ...factorDefinitions[2],
      value: tenant.tags.includes('SPO down') ? 'Unavailable' : tenant.tags.includes('No SPO subscription') ? 'No subscription' : 'Available',
      score: tenant.tags.includes('SPO down') ? 0 : 15,
    },
    { ...factorDefinitions[3], value: tenant.licenseTotal === 0 ? 'No subscribed seats' : `${licensePct}% utilized`, score: tenant.licenseTotal === 0 ? 10 : licensePct > 95 ? 7 : licensePct >= 85 ? 12 : 15 },
    { ...factorDefinitions[4], value: `${tenant.domainsVerified}/${tenant.domainsTotal} verified`, score: tenant.domainsVerified === tenant.domainsTotal ? 10 : 5 },
    { ...factorDefinitions[5], value: tenant.appId && tenant.hasSecret ? 'Tenant credentials configured' : 'Missing tenant app or secret', score: tenant.appId && tenant.hasSecret ? 10 : 0 },
    { ...factorDefinitions[6], value: tenant.lastSync, score: 5 },
  ]

  const archiveTenant = async () => {
    if (!window.confirm(t('Archive {name}? It will be hidden from the dashboard, tenant switcher, and bulk sync. You can restore it from the Archived tenants view.', { name: tenant.name }))) return
    try {
      await apiPost(`/tenants/${tenant.id}/archive`, {})
      await refresh()
      push({ title: t('Tenant archived'), detail: tenant.name })
      navigate('/tenants')
    } catch (err) {
      push({ title: t('Archive failed'), detail: err instanceof Error ? err.message : t('The backend rejected the request.'), tone: 'danger' })
    }
  }

  const copyTenantId = async () => {
    try {
      await navigator.clipboard.writeText(tenant.tenantId)
      push({ title: 'Tenant ID copied', detail: tenant.tenantId })
    } catch {
      push({ title: 'Copy failed', detail: 'Clipboard access is not available.', tone: 'danger' })
    }
  }

  const openReveal = () => {
    setRevealPassword('')
    setRevealedSecret('')
    setRevealOpen(true)
  }

  const closeReveal = () => {
    setRevealOpen(false)
    setRevealPassword('')
    setRevealedSecret('')
  }

  const revealSecret = async () => {
    if (!revealPassword) return
    setRevealBusy(true)
    try {
      const result = await apiPost<{ data: { secret: string } }>(`/tenants/${tenant.id}/secret/reveal`, { password: revealPassword })
      setRevealedSecret(result.data.secret)
      setRevealPassword('')
      push({ title: 'Secret revealed', detail: 'Copy it now; closing this dialog clears it from the page.' })
    } catch (err) {
      push({ title: 'Reveal failed', detail: err instanceof Error ? err.message : 'Re-authentication failed.', tone: 'danger' })
    } finally {
      setRevealBusy(false)
    }
  }

  const copyRevealedSecret = async () => {
    try {
      await navigator.clipboard.writeText(revealedSecret)
      push({ title: 'Secret copied', detail: 'Store it in your secret manager immediately.' })
    } catch {
      push({ title: 'Copy failed', detail: 'Select and copy the value manually.', tone: 'danger' })
    }
  }

  const appSecretLabel = (app: (typeof tenantApps)[number]) => {
    if (app.secretKnown === false) return { tone: 'neutral' as const, text: 'Unknown' }
    if (app.secretKnown === true && !app.secretEndDate) return { tone: 'danger' as const, text: 'No secret' }
    if (app.secretDays < 0) return { tone: 'danger' as const, text: `${Math.abs(app.secretDays)}d expired` }
    if (app.secretEndDate && app.secretDays > 365) return { tone: 'neutral' as const, text: app.secretEndDate.slice(0, 10) }
    return { tone: app.secretDays < 30 ? 'warning' as const : 'success' as const, text: `${app.secretDays} days` }
  }

  return (
    <>
      <PageHeader
        eyebrow="Tenant detail"
        title={tenant.name}
        description={`${tenant.domain} · Tenant ID ${tenant.tenantId.slice(0, 8)}…`}
        actions={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setEditOpen(true)} disabled={!isAdmin} title={isAdmin ? 'Edit tenant credentials and display settings' : 'Administrator role required'}><Pencil size={15} /> Edit</button>
            <button className="btn btn-secondary btn-sm" onClick={() => void archiveTenant()} disabled={!canWrite || tenants.length <= 1} title={tenants.length <= 1 ? t('At least one active tenant is required') : canWrite ? 'Archive this tenant' : 'Read-only role'}><Archive size={15} /> Archive</button>
            <button className="btn btn-secondary btn-sm" onClick={copyTenantId}><Copy size={15} /> Copy ID</button>
            <button className="btn btn-secondary btn-sm" onClick={openReveal} disabled={!tenant.hasSecret || !isAdmin} title={!isAdmin ? 'Administrator role required' : tenant.hasSecret ? 'Reveal the stored tenant client secret' : 'No stored client secret'}><KeyRound size={15} /> Reveal secret</button>
            <button className="btn btn-secondary btn-sm" onClick={syncTenant} disabled={syncing || !canWrite} title={canWrite ? 'Sync health metrics from Microsoft Graph' : 'Read-only role'}><RotateCw size={15} /> {syncing ? 'Syncing…' : 'Sync'}</button>
            <button
              className="btn btn-primary btn-sm"
              disabled={!canWrite}
              onClick={async () => {
                try {
                  await activateTenant(tenant.id)
                  navigate(`/t/${tenant.id}/users`)
                } catch (err) {
                  push({ title: 'Tenant switch failed', detail: err instanceof Error ? err.message : 'The backend rejected the activation.', tone: 'danger' })
                }
              }}
            >
              Switch tenant <ArrowRight size={15} />
            </button>
          </>
        }
      />

      {tenantTabError ? <div className="inline-empty">{tenantTabError}</div> : null}

      {tenant.metricsAvailable === false ? (
        <div className="banner banner-warning">
          <ShieldCheck size={18} />
          <div>
            <strong>Tenant not synced yet</strong>
            <p>Run a Graph sync to collect users, administrators, licenses, domains and secret expiry. Until then, zero values and “No admin” are not real findings.</p>
          </div>
          <button className="btn btn-primary btn-sm" onClick={syncTenant} disabled={syncing || !canWrite}>{syncing ? 'Syncing…' : 'Sync now'}</button>
        </div>
      ) : tenant.healthTone !== 'healthy' ? (
        <div className={`banner banner-${tenant.healthTone === 'critical' ? 'danger' : 'warning'}`}>
          <ShieldCheck size={18} />
          <div>
            <strong>{tenant.healthTone === 'critical' ? 'Immediate attention required' : 'Tenant needs attention'}</strong>
            <p>{tenant.tags.join(' · ')}. Review the health factors and recommended actions below.</p>
          </div>
          <button className="btn btn-secondary btn-sm" onClick={() => setTab('overview')}>Review</button>
        </div>
      ) : null}

      <div className="tenant-hero card">
        <div className="tenant-hero-main">
          <span className="tenant-avatar tenant-avatar-lg" style={{ background: tenant.color }}>{tenant.initials}</span>
          <div>
            <div className="tenant-title-line">
              <h2>{tenant.name}</h2>
              <Badge tone={tenant.status === 'Active' ? 'success' : 'warning'} dot>{tenant.status}</Badge>
            </div>
            <p>{tenant.domain}</p>
            <div className="tenant-tags">
              {tenant.tags.map((tag) => <Badge key={tag} tone={tag.includes('No admin') || tag.includes('expired') ? 'danger' : tag.includes('expiring') || tag.includes('License') ? 'warning' : 'neutral'}>{tag}</Badge>)}
            </div>
          </div>
        </div>
        <div className="tenant-hero-health">
          {tenant.metricsAvailable === false ? <span className="health-unknown">—</span> : <HealthRing score={tenant.health} size={72} />}
          <div>
            <strong>{tenant.metricsAvailable === false ? 'Not synced' : tenant.healthTone === 'healthy' ? 'Healthy' : tenant.healthTone === 'warning' ? 'Warning' : 'Critical'}</strong>
            <span>Health score</span>
          </div>
        </div>
        <div className="tenant-hero-metrics">
          <div><span>Users</span><strong>{tenant.metricsAvailable === false ? '—' : tenant.users.toLocaleString()}</strong></div>
          <div><span>Admins</span><strong>{tenant.metricsAvailable === false ? '—' : tenant.admins}</strong></div>
          <div><span>License</span><strong>{tenant.metricsAvailable === false ? '—' : `${licensePct}%`}</strong></div>
          <div><span>Domains</span><strong>{tenant.metricsAvailable === false ? '—' : `${tenant.domainsVerified}/${tenant.domainsTotal}`}</strong></div>
        </div>
      </div>

      <Tabs
        tabs={[
          { id: 'overview', label: 'Overview' },
          { id: 'users', label: `Users (${tenant.users.toLocaleString()})` },
          { id: 'licenses', label: 'Licenses' },
          { id: 'domains', label: 'Domains' },
          { id: 'apps', label: 'Applications' },
          { id: 'usage', label: 'Usage' },
          { id: 'activity', label: 'Activity' },
        ]}
        active={tab}
        onChange={setTab}
      />

      {tab === 'overview' ? (
        <div className="dashboard-grid">
          <Card className="span-8">
            <CardHeader title="Health factors" description="Weighted score across operational signals" action={<Badge tone={tenant.metricsAvailable === false ? 'neutral' : tenant.healthTone === 'healthy' ? 'success' : tenant.healthTone === 'warning' ? 'warning' : 'danger'}>{tenant.metricsAvailable === false ? '—' : `${tenant.health}/100`}</Badge>} />
            {tenant.metricsAvailable === false ? (
              <div className="inline-empty">Health factors will appear after the first Graph sync.</div>
            ) : (
              <div className="factor-list">
                {factors.map((factor) => (
                  <div className="factor-row" key={factor.key}>
                    <div className="factor-copy">
                      <strong>{factor.label}</strong>
                      <span>{factor.value}</span>
                    </div>
                    <div className="factor-bar"><ProgressBar value={(factor.score / factor.weight) * 100} tone={factor.score / factor.weight < 0.5 ? 'danger' : factor.score / factor.weight < 0.8 ? 'warning' : 'success'} /></div>
                    <span className="factor-score">{factor.score}/{factor.weight}</span>
                  </div>
                ))}
              </div>
            )}
          </Card>
          <Card className="span-4">
            <CardHeader title="Recommended actions" description="Fix the highest-impact issues first" />
            {tenant.metricsAvailable === false ? (
              <div className="inline-empty">Run a sync to generate recommendations.</div>
            ) : (
              <div className="action-list">
                {tenant.admins === 0 ? <div className="action-item"><span className="action-index">1</span><div><strong>Restore an administrator</strong><p>Promote a trusted user to Global Administrator or re-enable the disabled break-glass account.</p></div></div> : null}
                {secretKnown && secretConfigured && tenant.secretDays < 30 ? <div className="action-item"><span className="action-index">1</span><div><strong>Rotate the app secret</strong><p>The credential expires in {Math.max(0, tenant.secretDays)} days. Rotate it before the next report run.</p></div></div> : null}
                {tenant.domainsVerified < tenant.domainsTotal ? <div className="action-item"><span className="action-index">2</span><div><strong>Verify pending domains</strong><p>Add the missing TXT record or connect Cloudflare to automate DNS verification.</p></div></div> : null}
                {licensePct > 90 ? <div className="action-item"><span className="action-index">3</span><div><strong>Review license capacity</strong><p>Only {tenant.licenseTotal - tenant.licenseUsed} seats remain. Reclaim seats from disabled users or add capacity.</p></div></div> : null}
                <div className="action-item"><span className="action-index">4</span><div><strong>Schedule a health report</strong><p>Generate a weekly snapshot so regressions are visible before users report them.</p></div></div>
              </div>
            )}
          </Card>
          <ChartCard
            className="span-12"
            title="Tenant history"
            description="Assigned vs available seats from daily snapshots"
            action={<Badge tone={tenantHistory.history.length >= 2 ? 'success' : 'neutral'}>{tenantHistory.history.length} snapshots</Badge>}
          >
            {tenantHistory.loading ? (
              <div className="chart-empty">Loading tenant history…</div>
            ) : tenantHistory.error ? (
              <div className="chart-empty">{tenantHistory.error}</div>
            ) : tenantHistory.history.length >= 2 ? (
              <LicenseLineChart data={tenantHistory.history.map((point) => ({
                month: point.date.slice(5),
                assigned: point.licenseUsed,
                available: Math.max(0, point.licenseTotal - point.licenseUsed),
              }))} />
            ) : (
              <div className="chart-empty">No tenant history yet. At least two daily snapshots are needed for a trend.</div>
            )}
          </ChartCard>
          <Card className="span-12">
            <CardHeader title="Recent tenant activity" description="Audit events scoped to this tenant" action={<Link to="/operations" className="text-link">View all</Link>} />
            <div className="timeline">
              {tenantActivity.length ? tenantActivity.map((event) => (
                <div className="timeline-item" key={event.id}>
                  <span className={`timeline-dot ${event.result}`} />
                  <div className="timeline-main"><strong>{event.action}</strong><span>{event.target}</span></div>
                  <div className="timeline-meta"><span>{event.actor}</span><small>{event.time}</small></div>
                </div>
              )) : <div className="inline-empty">No activity recorded for this tenant yet.</div>}
            </div>
          </Card>
        </div>
      ) : null}

      {tab === 'users' ? (
        <Card>
          <CardHeader title="Users" description={`${tenant.users.toLocaleString()} users in ${tenant.name}`} action={<Link className="btn btn-secondary btn-sm" to={`/t/${tenant.id}/users`}><Users size={15} /> Open user management</Link>} />
          <div className="compact-list">
            {tenantUsers.map((user) => (
              <div className="compact-row" key={user.id}>
                <Avatar initials={user.initials} color={user.color} size="sm" />
                <div><strong>{user.name}</strong><span>{user.upn}</span></div>
                <Badge tone={user.status === 'Enabled' ? 'success' : user.status === 'Disabled' ? 'neutral' : 'warning'} dot>{user.status}</Badge>
                <span className="muted">{user.role}</span>
              </div>
            ))}
          </div>
        </Card>
      ) : null}

      {tab === 'licenses' ? (
        <Card>
          <CardHeader title="Licenses" description="Seats and utilization for this tenant" />
          <table className="data-table">
            <thead><tr><th>SKU</th><th>Status</th><th className="num">Total</th><th className="num">Assigned</th><th>Utilization</th></tr></thead>
            <tbody>
              {tenantLicenses.slice(0, 6).map((sku) => (
                <tr key={sku.id}>
                  <td><strong>{sku.name}</strong><span className="cell-sub mono">{sku.code ?? sku.skuPartNumber ?? sku.id}</span></td>
                  <td><Badge tone={sku.status === 'Enabled' ? 'success' : sku.status === 'Warning' ? 'warning' : 'neutral'} dot>{sku.status}</Badge></td>
                  <td className="num">{sku.total.toLocaleString()}</td>
                  <td className="num">{sku.assigned.toLocaleString()}</td>
                  <td><div className="util-cell"><ProgressBar value={pct(sku.assigned, sku.total)} /><span>{pct(sku.assigned, sku.total)}%</span></div></td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      ) : null}

      {tab === 'domains' ? (
        <Card>
          <CardHeader title="Domains" description="Verification and DNS status" />
          <table className="data-table">
            <thead><tr><th>Domain</th><th>Status</th><th>Type</th><th>DNS record</th><th>Cloudflare</th></tr></thead>
            <tbody>
              {tenantDomains.map((domain) => (
                <tr key={domain.id}>
                  <td><strong>{domain.domain}</strong></td>
                  <td><Badge tone={domain.status === 'Verified' ? 'success' : domain.status === 'Unverified' ? 'danger' : 'warning'} dot>{domain.status}</Badge></td>
                  <td>{domain.type}</td>
                  <td className="mono">{domain.dns}</td>
                  <td>{domain.cloudflare ? <Badge tone="info">Connected</Badge> : <span className="muted">—</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      ) : null}

      {tab === 'apps' ? (
        <>
          <Card>
            <CardHeader
              title="Applications"
              description="App registrations returned by Microsoft Graph for this tenant."
              action={<Link className="btn btn-secondary btn-sm" to={`/t/${tenant.id}/apps`}>Open Applications</Link>}
            />
          </Card>
          {tenantApps.length ? (
            <div className="app-grid">
              {tenantApps.map((app) => {
                const secret = appSecretLabel(app)
                return (
                  <Card key={app.appId} className="app-card">
                    <div className="app-card-head">
                      <div><strong>{app.name}</strong><span className="mono">{app.appId.slice(0, 13)}…</span></div>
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
                      <span title={app.permissionCheckError}>
                        <Badge tone={app.permissionsKnown === false ? 'neutral' : app.missing ? 'warning' : 'success'}>
                          {app.permissionsKnown === false ? 'Permission diff unavailable' : app.missing ? `${app.missing} missing` : 'All required permissions'}
                        </Badge>
                      </span>
                    </div>
                  </Card>
                )
              })}
            </div>
          ) : (
            <div className="inline-empty">No applications returned. Check the Application.Read.All permission for this tenant.</div>
          )}
        </>
      ) : null}

      {tab === 'usage' ? (
        <div className="dashboard-grid">
          {([
            { key: 'mailbox' as const, title: 'Mailbox usage', description: 'Tenant-wide Exchange mailbox activity and storage', icon: Mail, file: 'mailbox' },
            { key: 'oneDrive' as const, title: 'OneDrive usage', description: 'Tenant-wide OneDrive account storage and activity', icon: HardDrive, file: 'onedrive' },
            { key: 'sharePoint' as const, title: 'SharePoint usage', description: 'Tenant-wide SharePoint site storage and activity', icon: Cloud, file: 'sharepoint' },
          ]).map(({ key, title, description, icon: Icon, file }) => {
            const report = tenantUsage.usage?.[key]
            const isSharePoint = key === 'sharePoint'
            return (
              <Card className="span-4" key={key}>
                <CardHeader
                  title={title}
                  description={description}
                  action={report?.available ? <a className="btn btn-secondary btn-sm" href={`${API_BASE}/tenants/${tenant.id}/usage/${file}/csv`} download><Download size={14} /> CSV</a> : <Icon size={16} />}
                />
                {tenantUsage.loading ? <div className="inline-empty">Loading usage report…</div> : null}
                {!tenantUsage.loading && tenantUsage.error ? <div className="inline-empty">{tenantUsage.error}</div> : null}
                {!tenantUsage.loading && !tenantUsage.error && report && !report.available ? <div className="inline-empty">{report.error || 'Usage report is not available.'}</div> : null}
                {!tenantUsage.loading && !tenantUsage.error && report?.available ? (
                  <>
                    <div className="detail-grid">
                      <div><span>{isSharePoint ? 'Sites' : 'Accounts'}</span><strong>{isSharePoint ? report.sites ?? report.accounts ?? 0 : report.accounts ?? 0}</strong></div>
                      <div><span>Active 30d</span><strong>{report.active ?? 0}</strong></div>
                      <div><span>Inactive</span><strong>{report.inactive ?? 0}</strong></div>
                      <div><span>Storage used</span><strong>{bytes(report.storageBytes)}</strong></div>
                      {report.itemCount !== undefined ? <div><span>{isSharePoint ? 'Files' : 'Items'}</span><strong>{report.itemCount.toLocaleString()}</strong></div> : null}
                      {report.activeItemCount !== undefined ? <div><span>Active files</span><strong>{report.activeItemCount.toLocaleString()}</strong></div> : null}
                      {report.storageAllocatedBytes !== undefined ? <div><span>Allocated</span><strong>{bytes(report.storageAllocatedBytes)}</strong></div> : null}
                    </div>
                    <div className="table-wrap">
                      <table className="data-table">
                        <thead><tr><th>{isSharePoint ? 'Site' : 'Account'}</th><th>{isSharePoint ? 'Owner' : 'UPN'}</th><th>Last activity</th><th className="num">Storage</th></tr></thead>
                        <tbody>
                          {(report.top ?? []).map((item, index) => (
                            <tr key={`${item.url ?? item.upn ?? item.name}-${index}`}>
                              <td className={isSharePoint ? 'mono' : undefined}>{item.url ?? item.name ?? '—'}</td>
                              <td className={isSharePoint ? undefined : 'mono'}>{isSharePoint ? item.owner ?? item.ownerUpn ?? '—' : item.upn ?? '—'}</td>
                              <td>{item.lastActivity || '—'}</td>
                              <td className="num">{bytes(item.storageBytes)}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                    <p className="form-help">Tenant-wide report. The table shows the top 10 items by storage; the total count is shown above. Microsoft Graph may anonymize names, UPNs, and site URLs according to tenant privacy settings. Refreshed: {report.refreshedAt || '—'}.</p>
                  </>
                ) : null}
              </Card>
            )
          })}
        </div>
      ) : null}

      {tab === 'activity' ? (
        <Card>
          <CardHeader title="Activity" description="Audit events for this tenant" />
          <div className="timeline">
            {tenantActivity.length ? tenantActivity.map((event) => (
              <div className="timeline-item" key={event.id}>
                <span className={`timeline-dot ${event.result}`} />
                <div className="timeline-main"><strong>{event.action}</strong><span>{event.target}</span></div>
                <div className="timeline-meta"><span>{event.actor}</span><small>{event.time}</small></div>
              </div>
            )) : <div className="inline-empty">No audit events recorded for this tenant yet.</div>}
          </div>
        </Card>
      ) : null}

      <Modal
        open={revealOpen}
        title={revealedSecret ? 'Stored client secret' : 'Reveal stored client secret'}
        onClose={closeReveal}
        footer={
          revealedSecret ? (
            <button className="btn btn-primary btn-sm" onClick={closeReveal}>Done</button>
          ) : (
            <>
              <button className="btn btn-secondary btn-sm" onClick={closeReveal} disabled={revealBusy}>Cancel</button>
              <button className="btn btn-primary btn-sm" onClick={revealSecret} disabled={revealBusy || !revealPassword}>
                {revealBusy ? 'Verifying…' : 'Reveal secret'}
              </button>
            </>
          )
        }
      >
        {revealedSecret ? (
          <>
            <div className="danger-note">This is the tenant credential stored in the local database. Copy it now; closing this dialog removes it from the page.</div>
            <label className="field field-full">
              <span>Stored client secret</span>
              <input className="mono" value={revealedSecret} readOnly onFocus={(event) => event.target.select()} />
            </label>
            <div className="app-card-actions">
              <button className="btn btn-secondary btn-sm" onClick={copyRevealedSecret}><Copy size={14} /> Copy secret</button>
            </div>
            <p className="form-help">This reveal was recorded in the audit log. The secret is not stored in frontend state after this dialog closes.</p>
          </>
        ) : (
          <>
            <p className="modal-copy">Re-enter your current platform administrator password to reveal the client secret stored in `ta_office_info`. This action is audited.</p>
            <label className="field field-full">
              <span>Current password</span>
              <input type="password" autoComplete="current-password" value={revealPassword} onChange={(event) => setRevealPassword(event.target.value)} autoFocus />
            </label>
          </>
        )}
      </Modal>

      <TenantFormDrawer
        open={editOpen}
        mode="edit"
        tenant={tenant}
        onClose={() => setEditOpen(false)}
        onSaved={async () => {
          await refresh()
          setEditOpen(false)
        }}
        onDeleted={async () => {
          await refresh()
          setEditOpen(false)
          navigate('/tenants')
        }}
      />
    </>
  )
}
