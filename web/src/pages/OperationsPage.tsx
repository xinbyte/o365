import { useState } from 'react'
import { Activity, CheckCircle2, ChevronLeft, ChevronRight, Clock3, Download, Info, RefreshCw, RotateCw, Search, Trash2, TriangleAlert, Workflow } from 'lucide-react'
import { apiGet } from '../api/client'
import { useAuditEvents, useData, useJobs } from '../lib/data'
import { useToast } from '../lib/toast'
import { useAuth } from '../lib/auth'
import type { Job } from '../types'
import { Badge, Card, CardHeader, Modal, PageHeader, ProgressBar } from '../components/ui'

const jobLabels: Record<string, string> = {
  'user.delete': 'Bulk user delete',
  'license.assign': 'Bulk license assignment',
  'tenant.sync': 'Tenant metrics sync',
  'report.health': 'Tenant health report',
}

function jobLabel(type: string) {
  return jobLabels[type] ?? type
}

function jobTone(status: string) {
  if (status === 'SUCCEEDED') return 'success' as const
  if (status === 'RUNNING') return 'info' as const
  if (status === 'PARTIAL') return 'warning' as const
  if (status === 'FAILED') return 'danger' as const
  if (status === 'CANCELLED') return 'neutral' as const
  return 'neutral' as const
}

function formatTime(value: string | number | undefined) {
  if (value === undefined || value === null || value === '') return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString()
}

const auditPageSize = 20

export default function OperationsPage() {
  const { jobs, loading: jobsLoading, error: jobsError, refresh, cancel, retry, remove } = useJobs()
  const { push } = useToast()
  const { canWrite } = useAuth()
  const [auditDraft, setAuditDraft] = useState({ actor: '', action: '', target: '' })
  const [auditFilters, setAuditFilters] = useState({ actor: '', action: '', target: '' })
  const [auditPage, setAuditPage] = useState(1)
  const [detailJob, setDetailJob] = useState<Job | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const { events: auditEvents, loading: auditLoading, error: auditError, meta: auditMeta } = useAuditEvents({
    ...auditFilters,
    page: auditPage,
    size: auditPageSize,
  })
  const { tenants } = useData()
  const auditPageCount = Math.max(1, Math.ceil(auditMeta.total / auditPageSize))
  const currentAuditPage = Math.min(auditPage, auditPageCount)

  const running = jobs.filter((job) => job.status === 'RUNNING').length
  const queued = jobs.filter((job) => job.status === 'QUEUED').length
  const succeeded = jobs.filter((job) => job.status === 'SUCCEEDED').length
  const failed = jobs.filter((job) => job.status === 'FAILED' || job.status === 'PARTIAL').length

  const tenantName = (id: string) => tenants.find((tenant) => tenant.id === id)?.name ?? (id ? id : 'Portfolio')

  const applyAuditFilters = () => {
    setAuditPage(1)
    setAuditFilters({ ...auditDraft })
  }

  const clearAuditFilters = () => {
    const empty = { actor: '', action: '', target: '' }
    setAuditDraft(empty)
    setAuditFilters(empty)
    setAuditPage(1)
  }

  const openJob = async (id: string) => {
    setDetailLoading(true)
    try {
      const result = await apiGet<{ data: Job }>(`/jobs/${id}`)
      setDetailJob(result.data)
    } catch (err) {
      push({ title: 'Job details failed', detail: err instanceof Error ? err.message : 'Unable to load job.', tone: 'danger' })
    } finally {
      setDetailLoading(false)
    }
  }

  const deleteJob = async (id: string) => {
    if (!window.confirm('Delete this job from the job history?')) return
    try {
      await remove(id)
      if (detailJob?.id === id) setDetailJob(null)
      push({ title: 'Job deleted', detail: id, tone: 'info' })
    } catch (err) {
      push({ title: 'Delete job failed', detail: err instanceof Error ? err.message : 'The backend rejected the delete.', tone: 'danger' })
    }
  }

  const exportAudit = () => {
    const header = ['time', 'actor', 'action', 'target', 'tenant', 'result', 'detail']
    const lines = [header.join(',')]
    for (const event of auditEvents) {
      const values = [event.time, event.actor, event.action, event.target, event.tenant, event.result, event.detail ?? '']
      lines.push(values.map((value) => `"${String(value ?? '').replace(/"/g, '""')}"`).join(','))
    }
    const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = 'o365-audit.csv'
    link.click()
    URL.revokeObjectURL(link.href)
  }

  return (
    <>
      <PageHeader
        eyebrow="Operations"
        title="Job center & audit"
        description="Track asynchronous operations and review persisted administrative activity."
        actions={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => void refresh()}><RefreshCw size={15} /> Refresh</button>
            <button className="btn btn-secondary btn-sm" onClick={exportAudit} disabled={!auditEvents.length}><Download size={15} /> Export audit</button>
          </>
        }
      />

      <div className="kpi-grid kpi-grid-4">
        <Card className="mini-stat"><span>Running</span><strong>{running}</strong><Badge tone={running ? 'info' : 'neutral'} dot>{running ? 'Live' : 'Idle'}</Badge></Card>
        <Card className="mini-stat"><span>Succeeded</span><strong>{succeeded}</strong><Badge tone="success">Completed</Badge></Card>
        <Card className="mini-stat"><span>Partial / failed</span><strong>{failed}</strong><Badge tone={failed ? 'warning' : 'neutral'}>{failed ? 'Needs review' : 'Clear'}</Badge></Card>
        <Card className="mini-stat"><span>Queue depth</span><strong>{queued}</strong><Badge tone="neutral">{queued ? 'Waiting' : 'Healthy'}</Badge></Card>
      </div>

      <div className="dashboard-grid">
        <Card className="span-8">
          <CardHeader title="Jobs" description="Bulk actions and report generation" action={<Badge tone="neutral">{jobs.length} recent</Badge>} />
          <div className="job-list">
            {jobs.map((job) => (
              <div className="job-row" key={job.id}>
                <span className="job-icon"><Workflow size={16} /></span>
                <div className="job-main">
                  <div className="job-head">
                    <strong>{jobLabel(job.type)}</strong>
                    <Badge tone={jobTone(job.status)} dot>{job.status}</Badge>
                  </div>
                  <span>{tenantName(job.tenantId)} · {job.succeeded}/{job.total || '—'} succeeded · {job.failed} failed · {formatTime(job.createdAt)}</span>
                  <div className="job-progress">
                    <ProgressBar value={job.progress} tone={job.status === 'FAILED' ? 'danger' : job.status === 'PARTIAL' ? 'warning' : 'brand'} />
                    <span>{job.progress}%</span>
                  </div>
                  {job.error ? <span className="cell-sub text-danger">{job.error}</span> : null}
                </div>
                <div className="job-actions">
                  <button className="icon-btn icon-btn-sm" aria-label="Job details" title="Job details" onClick={() => void openJob(job.id)}><Info size={15} /></button>
                  {job.status === 'RUNNING' || job.status === 'QUEUED' ? (
                    <button className="icon-btn icon-btn-sm" aria-label="Cancel job" title="Cancel job" disabled={!canWrite} onClick={() => void cancel(job.id)}><Clock3 size={15} /></button>
                  ) : null}
                  {job.status === 'FAILED' || job.status === 'PARTIAL' || job.status === 'CANCELLED' ? (
                    <button className="icon-btn icon-btn-sm" aria-label="Retry job" title="Retry job" disabled={!canWrite} onClick={() => void retry(job.id)}><RotateCw size={15} /></button>
                  ) : null}
                  <a className="icon-btn icon-btn-sm" aria-label="Download result" title="Download result" href={`/api/v1/jobs/${job.id}/result`} target="_blank" rel="noreferrer"><Download size={15} /></a>
                  {job.status !== 'RUNNING' && job.status !== 'QUEUED' ? (
                    <button className="icon-btn icon-btn-sm" aria-label="Delete job" title="Delete job" disabled={!canWrite} onClick={() => void deleteJob(job.id)}><Trash2 size={15} /></button>
                  ) : null}
                </div>
              </div>
            ))}
            {!jobs.length ? <div className="inline-empty">{jobsLoading ? 'Loading jobs…' : jobsError ?? 'No jobs yet. Bulk actions and report runs will appear here.'}</div> : null}
          </div>
        </Card>

        <Card className="span-4">
          <CardHeader title="Audit log" description="Latest administrative events" action={<Activity size={16} />} />
          <div className="timeline">
            {auditEvents.slice(0, 7).map((event) => (
              <div className="timeline-item" key={event.id}>
                <span className={`timeline-dot ${event.result}`} />
                <div className="timeline-main"><strong>{event.action}</strong><span>{event.target}</span></div>
                <div className="timeline-meta"><span>{event.actor}</span><small>{event.time}</small></div>
              </div>
            ))}
            {!auditEvents.length ? <div className="inline-empty">{auditLoading ? 'Loading audit events…' : auditError ?? 'No audit events yet.'}</div> : null}
          </div>
        </Card>

        <Card className="span-12">
          <CardHeader title="Audit detail" description="Persisted administrative event log" action={<Badge tone="neutral">{auditMeta.total} events</Badge>} />
          <div className="table-toolbar audit-toolbar">
            <div className="search-box">
              <Search size={15} />
              <input value={auditDraft.actor} onChange={(event) => setAuditDraft({ ...auditDraft, actor: event.target.value })} placeholder="Filter actor..." aria-label="Filter audit actor" />
            </div>
            <div className="search-box">
              <Search size={15} />
              <input value={auditDraft.action} onChange={(event) => setAuditDraft({ ...auditDraft, action: event.target.value })} placeholder="Filter action..." aria-label="Filter audit action" />
            </div>
            <div className="search-box">
              <Search size={15} />
              <input value={auditDraft.target} onChange={(event) => setAuditDraft({ ...auditDraft, target: event.target.value })} placeholder="Filter target..." aria-label="Filter audit target" />
            </div>
            <div className="toolbar-actions">
              <button className="btn btn-secondary btn-sm" onClick={applyAuditFilters}>Apply</button>
              <button className="btn btn-ghost btn-sm" onClick={clearAuditFilters}>Clear</button>
            </div>
          </div>
          <div className="table-wrap">
            <table className="data-table">
              <thead><tr><th>Time</th><th>Actor</th><th>Action</th><th>Target</th><th>Tenant</th><th>Result</th></tr></thead>
              <tbody>
                {auditEvents.map((event) => (
                  <tr key={event.id}>
                    <td className="mono">{event.time}</td>
                    <td>{event.actor}</td>
                    <td><strong>{event.action}</strong></td>
                    <td>{event.target}</td>
                    <td>{event.tenant}</td>
                    <td><Badge tone={event.result === 'success' ? 'success' : 'danger'} dot>{event.result === 'success' ? 'Succeeded' : 'Failed'}</Badge></td>
                  </tr>
                ))}
                {!auditEvents.length ? <tr><td colSpan={6}><div className="inline-empty">{auditLoading ? 'Loading audit events…' : auditError ?? 'No audit events match these filters.'}</div></td></tr> : null}
              </tbody>
            </table>
          </div>
          <div className="table-footer">
            <span>{auditMeta.total} events · page {currentAuditPage} of {auditPageCount}</span>
            <div className="pagination">
              <button className="icon-btn icon-btn-sm" disabled={currentAuditPage === 1} onClick={() => setAuditPage(Math.max(1, currentAuditPage - 1))} aria-label="Previous audit page"><ChevronLeft size={16} /></button>
              <button className="icon-btn icon-btn-sm" disabled={currentAuditPage === auditPageCount} onClick={() => setAuditPage(Math.min(auditPageCount, currentAuditPage + 1))} aria-label="Next audit page"><ChevronRight size={16} /></button>
            </div>
          </div>
        </Card>
      </div>

      <div className="page-footnote">
        {running || queued ? <><TriangleAlert size={14} /> A job is running or queued. Progress refreshes every 3 seconds.</> : <><CheckCircle2 size={14} /> No active jobs.</>}
      </div>

      <Modal
        open={Boolean(detailJob) || detailLoading}
        title={detailLoading ? 'Loading job…' : 'Job details'}
        onClose={() => { setDetailJob(null); setDetailLoading(false) }}
        footer={<button className="btn btn-secondary btn-sm" onClick={() => { setDetailJob(null); setDetailLoading(false) }}>Close</button>}
      >
        {detailJob ? (
          <>
            <div className="detail-grid">
              <div><span>ID</span><strong className="mono">{detailJob.id}</strong></div>
              <div><span>Type</span><strong>{jobLabel(detailJob.type)}</strong></div>
              <div><span>Tenant</span><strong>{tenantName(detailJob.tenantId)}</strong></div>
              <div><span>Status</span><Badge tone={jobTone(detailJob.status)} dot>{detailJob.status}</Badge></div>
              <div><span>Progress</span><strong>{detailJob.progress}%</strong></div>
              <div><span>Result</span><strong>{detailJob.succeeded}/{detailJob.total || '—'} succeeded · {detailJob.failed} failed</strong></div>
              <div><span>Created</span><strong>{formatTime(detailJob.createdAt)}</strong></div>
              <div><span>Finished</span><strong>{formatTime(detailJob.finishedAt)}</strong></div>
            </div>
            {detailJob.error ? <div className="danger-note">{detailJob.error}</div> : null}
            {detailJob.result ? <p className="form-help">{detailJob.result}</p> : null}
          </>
        ) : (
          <div className="inline-empty">Loading job details…</div>
        )}
      </Modal>
    </>
  )
}
