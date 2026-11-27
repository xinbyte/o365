import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { isSafeInternalHref } from '../lib/safe'
import { AlertTriangle, Bell, CheckCircle2, Search } from 'lucide-react'
import type { NotificationItem } from '../types'
import { useNotifications } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { Badge, Card, CardHeader, PageHeader } from '../components/ui'

type Severity = 'all' | 'critical' | 'warning' | 'info'
type ReadState = 'all' | 'open' | 'acknowledged'

export default function AlertsPage() {
  const { items, unread, loading, error, refresh, markRead, markAll } = useNotifications()
  const { canWrite } = useAuth()
  const { push } = useToast()
  const navigate = useNavigate()
  const [severity, setSeverity] = useState<Severity>('all')
  const [readState, setReadState] = useState<ReadState>('all')
  const [query, setQuery] = useState('')

  const filtered = useMemo(() => items.filter((item) => {
    if (severity !== 'all' && item.severity !== severity) return false
    if (readState === 'open' && item.read) return false
    if (readState === 'acknowledged' && !item.read) return false
    const text = `${item.title} ${item.detail} ${item.tenant}`.toLowerCase()
    return !query || text.includes(query.toLowerCase())
  }), [items, severity, readState, query])

  const critical = items.filter((item) => item.severity === 'critical').length
  const warning = items.filter((item) => item.severity === 'warning').length
  const info = items.filter((item) => item.severity === 'info').length

  const acknowledge = async (item: NotificationItem) => {
    try {
      await markRead([item.id])
      push({ title: 'Alert acknowledged', detail: item.title })
    } catch (err) {
      push({ title: 'Acknowledge failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Insights"
        title="Alert center"
        description="Tenant health, failed audit events, and failed jobs in one place."
        actions={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => void refresh()}>Refresh</button>
            <button className="btn btn-secondary btn-sm" onClick={() => void markAll()} disabled={!unread || !canWrite}>Acknowledge all</button>
          </>
        }
      />

      {error ? <div className="inline-empty">{error}</div> : null}
      <div className="kpi-grid kpi-grid-4">
        <Card className="mini-stat"><span>Open</span><strong>{unread}</strong><Badge tone={unread ? 'warning' : 'success'}>{unread ? 'Needs attention' : 'Clear'}</Badge></Card>
        <Card className="mini-stat"><span>Critical</span><strong>{critical}</strong><Badge tone={critical ? 'danger' : 'neutral'}>Critical</Badge></Card>
        <Card className="mini-stat"><span>Warning</span><strong>{warning}</strong><Badge tone={warning ? 'warning' : 'neutral'}>Warning</Badge></Card>
        <Card className="mini-stat"><span>Info</span><strong>{info}</strong><Badge tone="neutral">Info</Badge></Card>
      </div>

      <Card>
        <CardHeader title="Alerts" description="Derived from tenant health, audit failures, and failed jobs" action={<Badge tone="neutral">{filtered.length} shown</Badge>} />
        <div className="table-toolbar">
          <div className="search-box"><Search size={15} /><input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search alerts..." /></div>
          <div className="filter-row">
            <select className="select" value={severity} onChange={(event) => setSeverity(event.target.value as Severity)}>
              <option value="all">All severities</option>
              <option value="critical">Critical</option>
              <option value="warning">Warning</option>
              <option value="info">Info</option>
            </select>
            <select className="select" value={readState} onChange={(event) => setReadState(event.target.value as ReadState)}>
              <option value="all">All states</option>
              <option value="open">Open</option>
              <option value="acknowledged">Acknowledged</option>
            </select>
          </div>
        </div>
        <div className="table-wrap">
          <table className="data-table">
            <thead><tr><th>Severity</th><th>Alert</th><th>Tenant</th><th>Time</th><th>State</th><th /></tr></thead>
            <tbody>
              {filtered.map((item) => (
                <tr key={item.id}>
                  <td><Badge tone={item.severity === 'critical' ? 'danger' : item.severity === 'warning' ? 'warning' : 'info'} dot>{item.severity}</Badge></td>
                  <td><div><strong>{item.title}</strong><span className="cell-sub">{item.detail}</span></div></td>
                  <td>{item.tenant}</td>
                  <td className="muted">{item.time}</td>
                  <td><Badge tone={item.read ? 'success' : 'neutral'} dot>{item.read ? 'Acknowledged' : 'Open'}</Badge></td>
                  <td>
                    <div className="row-actions">
                      {!item.read ? <button className="btn btn-ghost btn-xs" disabled={!canWrite} onClick={() => void acknowledge(item)}><CheckCircle2 size={13} /> Acknowledge</button> : null}
                      <button className="btn btn-ghost btn-xs" onClick={() => { if (isSafeInternalHref(item.href)) navigate(item.href) }}>Open <AlertTriangle size={13} /></button>
                    </div>
                  </td>
                </tr>
              ))}
              {!filtered.length ? <tr><td colSpan={6}><div className="inline-empty">{loading ? 'Loading alerts…' : error ?? 'No alerts match these filters.'}</div></td></tr> : null}
            </tbody>
          </table>
        </div>
        <div className="page-footnote"><Bell size={14} /> Alerts are derived from current operational data; acknowledging only changes read state.</div>
      </Card>
    </>
  )
}
