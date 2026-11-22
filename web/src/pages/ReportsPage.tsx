import { ArrowRight, BarChart3, CalendarDays, Download, FileSpreadsheet, HardDrive, KeyRound, Mail, Play, RefreshCw } from 'lucide-react'
import { usePortfolioHistory, useReports, useSettings } from '../lib/data'
import { useTenant } from '../lib/tenant'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { Badge, Card, CardHeader, PageHeader } from '../components/ui'
import { ChartCard, LicenseLineChart } from '../components/charts'

const reportCards = [
  { id: 'health', title: 'Tenant health', description: 'Admin availability, SPO, secrets, domains, and license status.', icon: BarChart3, available: true, status: 'Available', meta: 'On demand' },
  { id: 'license', title: 'License consumption', description: 'Seat allocation and utilization from daily snapshots.', icon: KeyRound, available: false, status: 'CSV report', meta: 'Daily snapshots only' },
  { id: 'exchange', title: 'Exchange activity', description: 'Mailbox activity and storage for the active tenant. Requires Reports.Read.All.', icon: Mail, available: false, status: 'Tenant CSV', meta: 'Current tenant only' },
  { id: 'onedrive', title: 'OneDrive usage', description: 'OneDrive storage and activity for the active tenant. Requires Reports.Read.All.', icon: HardDrive, available: false, status: 'Tenant CSV', meta: 'Current tenant only' },
  { id: 'users', title: 'User growth', description: 'Portfolio users over time from daily snapshots.', icon: FileSpreadsheet, available: false, status: 'CSV report', meta: 'Daily snapshots only' },
  { id: 'audit', title: 'Audit summary', description: 'Administrative actions and failures from the audit log.', icon: CalendarDays, available: false, status: 'CSV report', meta: 'Audit log only' },
]

function formatDate(value: string | number | undefined) {
  if (value === undefined || value === null || value === '') return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString()
}

export default function ReportsPage() {
  const { reports, loading, error: reportsError, refresh, runHealthReport } = useReports()
  const { current } = useTenant()
  const { canWrite } = useAuth()
  const { history, error: historyError } = usePortfolioHistory(30)
  const { settings } = useSettings()
  const { push } = useToast()
  const reportEnabled = settings?.integrations.reportEnabled ?? false
  const reportCron = settings?.items.find((item) => item.key === 'GEN_APP_RPT_CRON')?.value || 'Not configured'

  const run = async () => {
    try {
      const job = await runHealthReport()
      push({ title: 'Report queued', detail: job ? `Job ${job.id.slice(0, 8)} is running.` : 'Report job submitted.' })
      window.setTimeout(() => { void refresh() }, 2500)
    } catch (err) {
      push({ title: 'Report failed to start', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    }
  }

  const exportHistory = () => {
    const header = ['tenant', 'appId', 'reportDate', 'users', 'globalAdmins', 'enabledAdmins', 'disabledAdmins', 'spo']
    const lines = [header.join(',')]
    for (const report of reports) {
      lines.push([report.remarks, report.appId, formatDate(report.rptDt), report.totalUser, report.totalGlobalAdmin, report.enableGlobalAdmin, report.disableGlobalAdmin, report.spo]
        .map((value) => `"${String(value ?? '').replace(/"/g, '""')}"`).join(','))
    }
    const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = 'o365-report-history.csv'
    link.click()
    URL.revokeObjectURL(link.href)
  }

  return (
    <>
      <PageHeader
        eyebrow="Reports"
        title="Report center"
        description="Run tenant health snapshots and review report history. License and user cards show daily snapshots only; Exchange and OneDrive require Graph usage APIs."
        actions={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => void refresh()}><RefreshCw size={15} /> Refresh</button>
            <button className="btn btn-primary btn-sm" onClick={run} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Play size={15} /> Run health report</button>
          </>
        }
      />

      {reportsError ? <div className="inline-empty">{reportsError}</div> : null}
      <div className="report-grid">
        {reportCards.map((report) => {
          const Icon = report.icon
          const reportJob = reports.find((row) => row.runType === 'tenant.health')
          const status = report.id === 'health' ? (reports.length ? 'Available' : 'Ready') : report.status
          const exportable = report.id === 'license' || report.id === 'users' || report.id === 'audit'
          const usageFile = report.id === 'exchange' ? 'mailbox' : report.id === 'onedrive' ? 'onedrive' : null
          return (
            <Card className="report-card" key={report.id}>
              <div className="report-card-head">
                <span className="report-icon"><Icon size={18} /></span>
                <Badge tone={report.available || report.status === 'CSV report' ? 'success' : report.status === 'Tenant CSV' ? 'info' : 'neutral'} dot>{status}</Badge>
              </div>
              <h3>{report.title}</h3>
              <p>{report.description}</p>
              <div className="report-card-meta">
                <span>{report.meta}</span>
                {report.id === 'health' && reportJob ? <span>Last run {formatDate(reportJob.rptDt)}</span> : null}
              </div>
              <div className="report-card-actions">
                {exportable ? (
                  <a className="btn btn-secondary btn-sm" href={`/api/v1/reports/export/${report.id}`} download>
                    <Download size={14} /> Download CSV
                  </a>
                ) : usageFile ? (
                  <a className="btn btn-secondary btn-sm" href={`/api/v1/tenants/${current.id}/usage/${usageFile}/csv`} download>
                    <Download size={14} /> Download CSV
                  </a>
                ) : (
                  <button className="btn btn-secondary btn-sm" onClick={report.id === 'health' ? run : undefined} disabled={!report.available}>
                    <Play size={14} /> {report.available ? 'Run now' : 'Unavailable'}
                  </button>
                )}
                {report.available ? (
                  <button className="btn btn-ghost btn-sm" onClick={() => document.getElementById('report-runs')?.scrollIntoView({ behavior: 'smooth' })}>
                    Open <ArrowRight size={13} />
                  </button>
                ) : null}
              </div>
            </Card>
          )
        })}
      </div>

      <div className="dashboard-grid">
        <ChartCard className="span-8" title="License consumption trend" description="Assigned vs available seats from daily snapshots" action={<Badge tone="info">All tenants</Badge>}>
          {historyError ? (
            <div className="chart-empty">{historyError}</div>
          ) : history.length >= 2 ? (
            <LicenseLineChart data={history.map((point) => ({
              month: point.date.slice(5),
              assigned: point.licenseUsed,
              available: Math.max(0, point.licenseTotal - point.licenseUsed),
            }))} />
          ) : (
            <div className="chart-empty">No license history yet. At least two daily snapshots are needed for a trend.</div>
          )}
        </ChartCard>
        <Card className="span-4">
          <CardHeader title="Scheduled reports" description="Configured in Settings → System configuration" />
          <div className="schedule-list">
            <div className="schedule-item"><div><strong>Tenant health</strong><span>{reportCron}</span></div><Badge tone={reportEnabled ? 'success' : 'neutral'}>{reportEnabled ? 'On' : 'Off'}</Badge></div>
          </div>
          <button className="card-link" onClick={() => { window.location.href = '/app/settings' }}>Open settings <ArrowRight size={14} /></button>
        </Card>
      </div>

      <Card>
        <div id="report-runs" />
        <CardHeader title="Recent runs" description="Tenant health snapshots" action={<button className="btn btn-secondary btn-sm" onClick={exportHistory} disabled={!reports.length}><Download size={14} /> Export history</button>} />
        <div className="table-wrap">
          <table className="data-table">
            <thead><tr><th>Tenant</th><th>Status</th><th>Started</th><th className="num">Users</th><th className="num">Admins</th><th>SPO</th><th /></tr></thead>
            <tbody>
              {reports.map((report) => (
                <tr key={report.seqNo}>
                  <td><strong>{report.remarks}</strong><span className="cell-sub mono">{report.appId}</span></td>
                  <td><Badge tone="success" dot>{report.status}</Badge></td>
                  <td className="muted">{formatDate(report.rptDt)}</td>
                  <td className="num">{report.totalUser}</td>
                  <td className="num">{report.totalGlobalAdmin}</td>
                  <td>{report.spo}</td>
                  <td><a className="btn btn-ghost btn-xs" href={`/api/v1/reports/runs/${report.seqNo}/download`} target="_blank" rel="noreferrer"><Download size={13} /> CSV</a></td>
                </tr>
              ))}
              {!reports.length ? <tr><td colSpan={7}><div className="inline-empty">{loading ? 'Loading reports…' : reportsError ?? 'No report runs yet. Run a tenant health report to create one.'}</div></td></tr> : null}
            </tbody>
          </table>
        </div>
      </Card>

      <div className="page-footnote">
        <CalendarDays size={14} /> Tenant health reports run asynchronously. Track progress in Operations → Job Center.
      </div>
    </>
  )
}
