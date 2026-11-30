import { useState } from 'react'
import { ArrowRight, Cloud, Plus, ShieldAlert, Trash2 } from 'lucide-react'
import { DomainGlyph } from '../components/icons'
import { apiDelete, apiPost } from '../api/client'
import { useTenant } from '../lib/tenant'
import { useTenantDomains } from '../lib/data'
import { useToast } from '../lib/toast'
import { useAuth } from '../lib/auth'
import { Badge, Card, CardHeader, Modal, PageHeader } from '../components/ui'

export function DomainsPage() {
  const { current } = useTenant()
  const { canWrite, isAdmin } = useAuth()
  const { domains, error: domainsError, refresh: refreshDomains } = useTenantDomains(current.id)
  const { push } = useToast()
  const [addOpen, setAddOpen] = useState(false)
  const [domainName, setDomainName] = useState('')
  const [busyDomain, setBusyDomain] = useState<string | null>(null)
  const [dnsDomain, setDnsDomain] = useState<string | null>(null)
  const dnsDomainRecord = domains.find((domain) => domain.domain === dnsDomain)

  const addDomain = async () => {
    const value = domainName.trim()
    if (!value) return
    setBusyDomain('__add__')
    try {
      const result = await apiPost<{ data: { domain: string; status: string; dns?: string } }>(`/tenants/${current.id}/domains`, { domain: value })
      await refreshDomains()
      setAddOpen(false)
      setDomainName('')
      push({ title: 'Domain added', detail: result.data.dns ? `Verification record: ${result.data.dns}` : 'Publish the verification TXT record, then verify the domain.' })
    } catch (err) {
      push({ title: 'Add domain failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setBusyDomain(null)
    }
  }

  const verifyDomain = async (domain: string) => {
    setBusyDomain(domain)
    try {
      await apiPost(`/tenants/${current.id}/domains/${encodeURIComponent(domain)}/verify`)
      await refreshDomains()
      push({ title: 'Domain verified', detail: domain })
    } catch (err) {
      push({ title: 'Verification failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setBusyDomain(null)
    }
  }

  const removeDomain = async (domain: string) => {
    if (!window.confirm(`Delete ${domain}? Domain deletion is asynchronous and can take up to 24 hours.`)) return
    setBusyDomain(domain)
    try {
      await apiDelete(`/tenants/${current.id}/domains/${encodeURIComponent(domain)}`)
      await refreshDomains()
      push({ title: 'Domain deletion requested', detail: `${domain} may take up to 24 hours to disappear.`, tone: 'info' })
    } catch (err) {
      push({ title: 'Delete domain failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setBusyDomain(null)
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Domains"
        title="Domain list"
        description="Custom and default domains, DNS verification, and Cloudflare automation."
        actions={<button className="btn btn-primary btn-sm" onClick={() => setAddOpen(true)} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Plus size={15} /> Add domain</button>}
      />
      {domainsError ? <div className="inline-empty">{domainsError}</div> : null}
      <div className="summary-strip">
        <div className="summary-metric"><span>Total domains</span><strong>{domains.length}</strong></div>
        <div className="summary-metric"><span>Verified</span><strong>{domains.filter((d) => d.status === 'Verified').length}</strong></div>
        <div className="summary-metric"><span>Pending / unverified</span><strong>{domains.filter((d) => d.status !== 'Verified').length}</strong></div>
        <div className="summary-metric"><span>Cloudflare linked</span><strong>{domains.filter((d) => d.cloudflare).length}</strong></div>
      </div>
      <Card>
        <CardHeader title="Domains" description="Verification status and DNS records" action={<Badge tone="neutral">{domains.length} domains</Badge>} />
        <div className="table-wrap">
          <table className="data-table">
            <thead><tr><th>Domain</th><th>Tenant</th><th>Status</th><th>Type</th><th>DNS record</th><th>Cloudflare</th><th /></tr></thead>
            <tbody>
              {domains.map((domain) => (
                <tr key={domain.id}>
                  <td><div className="entity-cell"><span className="icon-tile"><DomainGlyph size={15} /></span><div><strong>{domain.domain}</strong><span>{domain.type} domain</span></div></div></td>
                  <td>{domain.tenant}</td>
                  <td><Badge tone={domain.status === 'Verified' ? 'success' : domain.status === 'Unverified' ? 'danger' : domain.status === 'Deleting' ? 'info' : 'warning'} dot>{domain.status}</Badge></td>
                  <td>{domain.type}</td>
                  <td className="mono">{domain.dns || '—'}</td>
                  <td>{domain.cloudflare ? <Badge tone="info"><Cloud size={11} /> Connected</Badge> : <span className="muted">—</span>}</td>
                  <td>
                    <div className="row-actions">
                      {domain.status === 'Deleting' ? (
                        <span className="muted">Deleting…</span>
                      ) : (
                        <>
                          <button className="btn btn-ghost btn-xs" onClick={() => setDnsDomain(domain.domain)}>View DNS</button>
                          {domain.status !== 'Verified' ? (
                            <button className="btn btn-ghost btn-xs" onClick={() => void verifyDomain(domain.domain)} disabled={!canWrite || busyDomain === domain.domain}>
                              {busyDomain === domain.domain ? 'Verifying…' : 'Verify'} <ArrowRight size={13} />
                            </button>
                          ) : null}
                        </>
                      )}
                      {domain.type === 'Custom' && domain.status !== 'Deleting' ? (
                        <button className="btn btn-ghost btn-xs text-danger" onClick={() => void removeDomain(domain.domain)} disabled={!isAdmin || busyDomain === domain.domain}>
                          <Trash2 size={13} /> Delete
                        </button>
                      ) : null}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
      <div className="page-footnote"><ShieldAlert size={14} /> Domain deletion is asynchronous and can take up to 24 hours. The UI must show a “Deleting” state and prevent duplicate requests.</div>

      <Modal
        open={addOpen}
        title="Add domain"
        onClose={() => setAddOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setAddOpen(false)} disabled={busyDomain === '__add__'}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={addDomain} disabled={busyDomain === '__add__' || !domainName.trim()}>
              {busyDomain === '__add__' ? 'Adding…' : 'Add domain'}
            </button>
          </>
        }
      >
        <p className="modal-copy">Add a custom domain, then publish the returned TXT record at your DNS provider. Cloudflare automation is not wired in this build.</p>
        <label className="field field-full">
          <span>Domain</span>
          <input value={domainName} onChange={(event) => setDomainName(event.target.value)} placeholder="contoso.com" autoFocus />
        </label>
      </Modal>

      <Modal
        open={Boolean(dnsDomain)}
        title={dnsDomain ? `DNS for ${dnsDomain}` : 'DNS record'}
        onClose={() => setDnsDomain(null)}
        footer={<button className="btn btn-secondary btn-sm" onClick={() => setDnsDomain(null)}>Close</button>}
      >
        {dnsDomainRecord ? (
          <>
            <div className="detail-grid">
              <div><span>Domain</span><strong>{dnsDomainRecord.domain}</strong></div>
              <div><span>Status</span><Badge tone={dnsDomainRecord.status === 'Verified' ? 'success' : 'warning'} dot>{dnsDomainRecord.status}</Badge></div>
              <div><span>Type</span><strong>{dnsDomainRecord.type}</strong></div>
              <div><span>Cloudflare</span><strong>{dnsDomainRecord.cloudflare ? 'Zone found' : 'Not found'}</strong></div>
            </div>
            <p className="modal-copy">DNS summary returned by Microsoft Graph:</p>
            <div className="danger-note mono">{dnsDomainRecord.dns || 'No TXT/MX/CNAME summary returned for this domain.'}</div>
          </>
        ) : <div className="inline-empty">Domain record is no longer available.</div>}
      </Modal>
    </>
  )
}

