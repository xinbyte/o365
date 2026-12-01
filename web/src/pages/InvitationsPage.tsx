import { useState } from 'react'
import { Copy, Plus, Trash2 } from 'lucide-react'
import { InvitationGlyph } from '../components/icons'
import { useTenant } from '../lib/tenant'
import { useTenantInvitations, useTenantLicenses } from '../lib/data'
import { useToast } from '../lib/toast'
import { useAuth } from '../lib/auth'
import { Badge, Card, CardHeader, Modal, PageHeader } from '../components/ui'

export function InvitationsPage() {
  const { current } = useTenant()
  const { canWrite } = useAuth()
  const { licenses } = useTenantLicenses(current.id)
  const { invitations, loading, error: invitationsError, create, revoke } = useTenantInvitations(current.id)
  const { push } = useToast()
  const [createOpen, setCreateOpen] = useState(false)
  const [count, setCount] = useState(1)
  const [selectedLicenses, setSelectedLicenses] = useState<string[]>([])
  const [startDt, setStartDt] = useState('')
  const [endDt, setEndDt] = useState('')
  const [suffix, setSuffix] = useState(current.domain)
  const [busy, setBusy] = useState(false)

  const openCreate = () => {
    setCount(1)
    setSelectedLicenses([])
    setStartDt('')
    setEndDt('')
    setSuffix(current.domain)
    setCreateOpen(true)
  }

  const submit = async () => {
    setBusy(true)
    try {
      await create({ count, licenses: selectedLicenses, startDt: startDt || undefined, endDt: endDt || undefined, suffix })
      push({ title: 'Invitations created', detail: `${count} code(s) generated.` })
      setCreateOpen(false)
    } catch (err) {
      push({ title: 'Invitation creation failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  const copyLink = async (invite: (typeof invitations)[number]) => {
    const link = `${window.location.origin}${invite.link ?? `/app/refer?inviteCd=${encodeURIComponent(invite.code)}`}`
    try {
      await navigator.clipboard.writeText(link)
      push({ title: 'Invitation link copied', detail: link })
    } catch {
      push({ title: 'Copy failed', detail: link, tone: 'danger' })
    }
  }

  const remove = async (invite: (typeof invitations)[number]) => {
    if (!window.confirm(`Revoke invitation ${invite.code}?`)) return
    try {
      await revoke(invite.id)
      push({ title: 'Invitation revoked', detail: invite.code, tone: 'danger' })
    } catch (err) {
      push({ title: 'Revoke failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Identity"
        title="Invitations"
        description="Invite-only registration links, assigned licenses, and lifecycle status."
        actions={<button className="btn btn-primary btn-sm" onClick={openCreate} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Plus size={15} /> Create invitation</button>}
      />
      <Card>
        <CardHeader title="Invitation codes" description="Share links are scoped to a tenant and license bundle" action={<Badge tone="neutral">{invitations.length} codes</Badge>} />
        <div className="table-wrap">
          <table className="data-table">
            <thead><tr><th>Code</th><th>Licenses</th><th>Status</th><th>Valid until</th><th>Suffix</th><th /></tr></thead>
            <tbody>
              {invitations.map((invite) => (
                <tr key={invite.id}>
                  <td><div className="entity-cell"><span className="icon-tile"><InvitationGlyph size={15} /></span><strong className="mono">{invite.code}</strong></div></td>
                  <td>{invite.licenses || '—'}</td>
                  <td><Badge tone={invite.status === 'Active' ? 'info' : invite.status === 'Used' ? 'success' : invite.status === 'Error' ? 'danger' : 'neutral'} dot>{invite.status}</Badge></td>
                  <td>{invite.validUntil ? new Date(invite.validUntil).toLocaleDateString() : 'No expiry'}</td>
                  <td>{invite.suffix || '—'}</td>
                  <td>
                    <div className="row-actions">
                      <button className="btn btn-ghost btn-xs" onClick={() => void copyLink(invite)}><Copy size={13} /> Copy link</button>
                      <button className="btn btn-ghost btn-xs text-danger" onClick={() => void remove(invite)} disabled={!canWrite || invite.status !== 'Active'}><Trash2 size={13} /> Revoke</button>
                    </div>
                  </td>
                </tr>
              ))}
              {!invitations.length ? <tr><td colSpan={6}><div className="inline-empty">{loading ? 'Loading invitations…' : invitationsError ?? 'No invitation codes yet.'}</div></td></tr> : null}
            </tbody>
          </table>
        </div>
      </Card>

      <Modal
        open={createOpen}
        title="Create invitation codes"
        onClose={() => setCreateOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setCreateOpen(false)} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={submit} disabled={busy}>{busy ? 'Creating…' : 'Create codes'}</button>
          </>
        }
      >
        <div className="form-grid">
          <label className="field"><span>Number of codes</span><input type="number" min={1} max={100} value={count} onChange={(event) => setCount(Number(event.target.value))} /></label>
          <label className="field"><span>Email suffix</span><input value={suffix} onChange={(event) => setSuffix(event.target.value)} placeholder={current.domain} /></label>
          <label className="field"><span>Valid from</span><input type="date" value={startDt} onChange={(event) => setStartDt(event.target.value)} /></label>
          <label className="field"><span>Valid until</span><input type="date" value={endDt} onChange={(event) => setEndDt(event.target.value)} /></label>
          <label className="field field-full">
            <span>Licenses (optional)</span>
            <select multiple value={selectedLicenses} onChange={(event) => setSelectedLicenses([...event.target.selectedOptions].map((option) => option.value))} className="select">
              {licenses.map((sku) => <option key={sku.skuId ?? sku.id} value={sku.skuId ?? sku.id}>{sku.name}</option>)}
            </select>
          </label>
        </div>
        <p className="form-help">Invitation codes are created in the local database. Share the generated `/app/refer?inviteCd=...` link with the recipient.</p>
      </Modal>
    </>
  )
}
