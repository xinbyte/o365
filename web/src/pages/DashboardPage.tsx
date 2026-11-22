import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { ArrowRight, Plus, RefreshCw, RotateCw, Sparkles } from 'lucide-react'
import { apiGet, apiPost } from '../api/client'
import { AlertGlyph, DomainGlyph, LicenseGlyph, ShieldGlyph, TenantGlyph, UsersGlyph } from '../components/icons'
import { bytes, nf, pct } from '../lib/format'
import { useAuditEvents, useData, usePortfolioHistory, usePortfolioUsage } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useLanguage } from '../lib/i18n'
import { useTenant } from '../lib/tenant'
import { useToast } from '../lib/toast'
import type { Alert, Job } from '../types'
import { Avatar, Badge, Card, CardHeader, HealthRing, KpiCard, PageHeader } from '../components/ui'
import { ChartCard, ExchangeChart, LicenseTrendChart, OneDriveDonut, UserGrowthChart } from '../components/charts'

export default function DashboardPage() {
  const navigate = useNavigate()
  const { tenants, source, error: dataError, refresh } = useData()
  const [historyDays, setHistoryDays] = useState(30)
  const { history: portfolioHistory, loading: historyLoading, error: historyError } = usePortfolioHistory(historyDays)
  const { events: auditItems, loading: auditLoading } = useAuditEvents({ size: 6 })
  const { canWrite } = useAuth()
  const { t } = useLanguage()
  const { current } = useTenant()
  const { push } = useToast()
  const [refreshing, setRefreshing] = useState(false)
  const [syncingAll, setSyncingAll] = useState(false)
  const [syncJobId, setSyncJobId] = useState<string>('')
  const showMockVisuals = source === 'mock'
  const portfolioUsage = usePortfolioUsage(!showMockVisuals)
  // Intentionally aggregate /tenants here: the dashboard needs per-tenant tags
  // for alert drill-down. /overview remains a lightweight portfolio endpoint.
  const totalUsers = tenants.reduce((sum, tenant) => sum + tenant.users, 0)
  const totalAdmins = tenants.reduce((sum, tenant) => sum + tenant.admins, 0)
  const totalAssigned = tenants.reduce((sum, tenant) => sum + tenant.licenseUsed, 0)
  const totalSeats = tenants.reduce((sum, tenant) => sum + tenant.licenseTotal, 0)
  const totalDomains = tenants.reduce((sum, tenant) => sum + tenant.domainsTotal, 0)
  const verifiedDomains = tenants.reduce((sum, tenant) => sum + tenant.domainsVerified, 0)
  const activeTenants = tenants.filter((tenant) => tenant.status === 'Active').length
  const riskTenants = [...tenants].filter((tenant) => tenant.metricsAvailable !== false && tenant.healthTone !== 'healthy').sort((a, b) => a.health - b.health).slice(0, 4)
  const liveAlerts: Alert[] = tenants.filter((tenant) => tenant.metricsAvailable !== false && tenant.healthTone !== 'healthy').map((tenant) => ({
    id: `live-${tenant.id}`,
    severity: tenant.healthTone === 'critical' ? 'critical' : 'warning',
    title: tenant.tags[0] ?? 'Tenant needs attention',
    tenant: tenant.name,
    detail: tenant.tags.join(' · '),
    time: tenant.lastSync,
  }))
  const alertItems = liveAlerts
  const openAlerts = alertItems.filter((alert) => alert.severity !== 'info').length
  const criticalAlerts = alertItems.filter((alert) => alert.severity === 'critical').length

  const refreshDashboard = async () => {
    setRefreshing(true)
    try {
      await refresh()
    } finally {
      setRefreshing(false)
    }
  }

  useEffect(() => {
    if (!syncJobId) return
    let active = true
    let timer = 0
    const check = async () => {
      try {
        const result = await apiGet<{ data: Job }>(`/jobs/${syncJobId}`)
        if (!active) return
        const job = result.data
        if (['SUCCEEDED', 'PARTIAL', 'FAILED', 'CANCELLED'].includes(job.status)) {
          window.clearInterval(timer)
          setSyncJobId('')
          push({
            title: job.status === 'FAILED' ? t('Sync all failed') : t('Sync all finished'),
            detail: t('{done}/{total} tenants synced, {failed} failed.', { done: job.succeeded, total: job.total, failed: job.failed }),
            tone: job.status === 'FAILED' ? 'danger' : job.failed > 0 ? 'info' : 'success',
          })
          // Refresh portfolios, history, audit and usage after the background job.
          window.setTimeout(() => window.location.reload(), 1200)
        }
      } catch {
        if (active) {
          window.clearInterval(timer)
          setSyncJobId('')
        }
      }
    }
    void check()
    timer = window.setInterval(check, 3000)
    return () => {
      active = false
      window.clearInterval(timer)
    }
  }, [syncJobId, push, t])

  const syncAllTenants = async () => {
    setSyncingAll(true)
    try {
      const result = await apiPost<{ data: Job }>('/tenants/sync-all', {})
      setSyncJobId(result.data.id)
      push({
        title: t('Sync all queued'),
        detail: t('Job {id} is running. Track progress in Operations → Job Center.', { id: result.data.id.slice(0, 8) }),
      })
    } catch (err) {
      push({
        title: t('Sync all failed to start'),
        detail: err instanceof Error ? err.message : t('The backend rejected the request.'),
        tone: 'danger',
      })
    } finally {
      setSyncingAll(false)
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Portfolio overview"
        title={t('Overview')}
        description="Tenant health, license capacity, and recent activity across your Microsoft 365 portfolio."
        actions={
          <>
            <Badge tone={source === 'mock' ? 'neutral' : 'success'} dot>{source === 'mock' ? 'Mock data' : 'Backend API'}</Badge>
            <select className="select select-compact" value={historyDays} onChange={(event) => setHistoryDays(Number(event.target.value))} aria-label="History range">
              <option value={7}>Last 7 days</option>
              <option value={30}>Last 30 days</option>
              <option value={90}>Last 90 days</option>
            </select>
            <button className="btn btn-secondary btn-sm" onClick={() => void syncAllTenants()} disabled={syncingAll || Boolean(syncJobId) || !canWrite || tenants.length === 0} title={canWrite ? t('Queue a Microsoft Graph metric sync for every tenant') : t('Read-only role')}><RotateCw size={15} className={syncingAll || syncJobId ? 'spin' : undefined} /> {syncingAll ? t('Queueing…') : syncJobId ? t('Syncing…') : t('Sync all')}</button>
            <button className="btn btn-secondary btn-sm" onClick={refreshDashboard} disabled={refreshing}><RefreshCw size={15} className={refreshing ? 'spin' : undefined} /> {refreshing ? t('Refreshing…') : t('Refresh')}</button>
            <button className="btn btn-primary btn-sm" onClick={() => navigate('/tenants?create=1')} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Plus size={15} /> Add tenant</button>
          </>
        }
      />

      {dataError ? <div className="inline-empty">{dataError}</div> : null}

      {!dataError && tenants.length === 0 ? (
        <div className="onboarding-banner">
          <TenantGlyph size={20} />
          <div>
            <strong>No tenants connected yet</strong>
            <p>Add your first Microsoft 365 tenant, validate its app credentials, and sync health metrics to unlock the dashboard.</p>
          </div>
          <Link to="/tenants?create=1" className="btn btn-primary btn-sm"><Plus size={15} /> Add tenant</Link>
        </div>
      ) : null}

      <div className="kpi-grid">
        <KpiCard label="Tenants" value={String(tenants.length)} delta={showMockVisuals ? '+1 this month' : undefined} tone="positive" icon={<TenantGlyph size={17} />} footnote={`${activeTenants} active`} />
        <KpiCard label="Users" value={nf.format(totalUsers)} delta={showMockVisuals ? '+3.2% MoM' : undefined} tone="positive" icon={<UsersGlyph size={17} />} footnote="Portfolio" />
        <KpiCard label="Administrators" value={String(totalAdmins)} delta={showMockVisuals ? '-2 disabled' : undefined} tone="negative" icon={<ShieldGlyph size={17} />} footnote="Privileged" />
        <KpiCard label="License utilization" value={`${pct(totalAssigned, totalSeats)}%`} delta={showMockVisuals ? '+4pp MoM' : undefined} tone="warning" icon={<LicenseGlyph size={17} />} footnote="Seats assigned" />
        <KpiCard label="Domains" value={`${verifiedDomains}/${totalDomains}`} delta={showMockVisuals ? '1 pending' : undefined} tone="negative" icon={<DomainGlyph size={17} />} footnote="Verified / total" />
        <KpiCard label="Open alerts" value={String(openAlerts)} delta={criticalAlerts ? `${criticalAlerts} critical` : undefined} tone="negative" icon={<AlertGlyph size={17} />} footnote="Needs attention" />
      </div>

      <div className="dashboard-grid">
        <ChartCard
          className="span-8"
          title="License utilization"
          description="Assigned vs available seats across the portfolio"
          action={<Badge tone="warning">{pct(totalAssigned, totalSeats)}% utilized</Badge>}
        >
          {showMockVisuals ? <LicenseTrendChart /> : historyLoading ? (
            <div className="chart-empty">Loading portfolio history…</div>
          ) : historyError ? (
            <div className="chart-empty">{historyError}</div>
          ) : portfolioHistory.length >= 2 ? (
            <LicenseTrendChart data={portfolioHistory.map((point) => ({
              month: point.date.slice(5),
              assigned: point.licenseUsed,
              available: Math.max(0, point.licenseTotal - point.licenseUsed),
            }))} />
          ) : (
            <div className="chart-empty">No portfolio history yet. A daily snapshot is recorded after each tenant sync; at least two days are needed for a trend.</div>
          )}
        </ChartCard>

        <Card className="span-4">
          <CardHeader title="Alerts" description="Actionable issues by severity" action={<Badge tone="danger">{openAlerts} open</Badge>} />
          <div className="alert-list">
            {alertItems.length ? alertItems.slice(0, 5).map((alert) => (
              <div className="alert-item" key={alert.id}>
                <span className={`alert-dot ${alert.severity}`} />
                <div className="alert-copy">
                  <strong>{alert.title}</strong>
                  <span>{alert.tenant} · {alert.time}</span>
                  <small>{alert.detail}</small>
                </div>
                <ArrowRight size={14} className="alert-arrow" />
              </div>
            )) : <div className="inline-empty">No active alerts for the current tenants.</div>}
          </div>
          <Link to="/alerts" className="card-link">View all alerts <ArrowRight size={14} /></Link>
        </Card>

        <ChartCard className="span-4" title="User growth" description="Portfolio users over time" action={<Badge tone={portfolioHistory.length >= 2 ? 'success' : 'neutral'}>{portfolioHistory.length >= 2 ? 'Live history' : 'No history'}</Badge>}>
          {showMockVisuals ? <UserGrowthChart /> : historyLoading ? (
            <div className="chart-empty">Loading portfolio history…</div>
          ) : historyError ? (
            <div className="chart-empty">{historyError}</div>
          ) : portfolioHistory.length >= 2 ? (
            <UserGrowthChart data={portfolioHistory.map((point) => ({
              month: point.date.slice(5),
              active: point.users,
              disabled: 0,
            }))} />
          ) : (
            <div className="chart-empty">No user history yet. Daily snapshots are recorded after tenant sync.</div>
          )}
        </ChartCard>

        {([
          { key: 'oneDrive' as const, title: 'OneDrive capacity', description: 'Portfolio OneDrive usage', mock: <OneDriveDonut /> },
          { key: 'mailbox' as const, title: 'Exchange activity', description: 'Portfolio mailbox usage', mock: <ExchangeChart /> },
          { key: 'sharePoint' as const, title: 'SharePoint capacity', description: 'Portfolio SharePoint usage', mock: <div className="chart-empty">Portfolio report</div> },
        ]).map(({ key, title, description, mock }) => {
          const report = portfolioUsage.usage?.[key]
          const total = key === 'sharePoint' ? report?.sites : report?.accounts
          return (
            <ChartCard
              className="span-4"
              key={key}
              title={title}
              description={description}
              action={<Badge tone={report?.available ? 'success' : 'neutral'}>{report?.available ? `${report.reports ?? 0}/${portfolioUsage.usage?.tenants ?? 0} tenants` : 'Unavailable'}</Badge>}
            >
              {showMockVisuals ? mock : portfolioUsage.loading ? (
                <div className="chart-empty">Loading usage…</div>
              ) : portfolioUsage.error ? (
                <div className="chart-empty">{portfolioUsage.error}</div>
              ) : !report?.available ? (
                <div className="chart-empty">No usage report available for connected tenants.</div>
              ) : (
                <div className="detail-grid">
                  <div><span>{key === 'sharePoint' ? 'Sites' : 'Accounts'}</span><strong>{total ?? 0}</strong></div>
                  <div><span>Active 30d</span><strong>{report.active ?? 0}</strong></div>
                  <div><span>Storage</span><strong>{bytes(report.storageBytes)}</strong></div>
                  <div><span>Reports</span><strong>{report.reports ?? 0}/{portfolioUsage.usage?.tenants ?? 0}</strong></div>
                </div>
              )}
              {!showMockVisuals && report?.available ? <Link to={`/tenants/${current.id}`} className="card-link">Open tenant usage <ArrowRight size={14} /></Link> : null}
            </ChartCard>
          )
        })}

        <Card className="span-8">
          <CardHeader title="Recent activity" description="Audit events across all tenants" action={<Link to="/operations" className="text-link">View audit log</Link>} />
          <div className="timeline">
            {auditItems.length ? auditItems.slice(0, 6).map((event) => (
              <div className="timeline-item" key={event.id}>
                <span className={`timeline-dot ${event.result}`} />
                <div className="timeline-main">
                  <strong>{event.action}</strong>
                  <span>{event.target}</span>
                </div>
                <div className="timeline-meta">
                  <span>{event.actor}</span>
                  <small>{event.tenant} · {event.time}</small>
                </div>
              </div>
            )) : <div className="inline-empty">{auditLoading ? 'Loading audit events…' : 'No audit events yet. Tenant and user changes will appear here.'}</div>}
          </div>
        </Card>

        <Card className="span-4">
          <CardHeader title="Top risk tenants" description="Lowest health scores" action={<Link to="/tenants" className="text-link">All tenants</Link>} />
          <div className="risk-list">
            {riskTenants.length ? riskTenants.map((tenant) => (
              <Link to={`/tenants/${tenant.id}`} className="risk-item" key={tenant.id}>
                <Avatar initials={tenant.initials} color={tenant.color} size="sm" />
                <div className="risk-copy">
                  <strong>{tenant.name}</strong>
                  <span>{tenant.tags.slice(0, 2).join(' · ')}</span>
                </div>
                <HealthRing score={tenant.health} size={36} />
              </Link>
            )) : <div className="inline-empty">No high-risk tenants. All health scores are above 85.</div>}
          </div>
          {riskTenants[0] ? (
            <div className="insight-callout">
              <Sparkles size={16} />
              <div>
                <strong>Recommended action</strong>
                <p>{riskTenants[0].name}: {riskTenants[0].tags.join(' · ')}. Open the tenant to review health factors and next steps.</p>
              </div>
            </div>
          ) : null}
        </Card>
      </div>

      <div className="page-footnote">
        <AlertGlyph size={14} />
        Health scores combine admin availability, secret expiry, SPO status, license utilization, domain verification, and API health.
      </div>
    </>
  )
}
