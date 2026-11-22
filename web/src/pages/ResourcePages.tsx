import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  ArrowRight,
  CheckCircle2,
  Cloud,
  Copy,
  Download,
  KeyRound,
  Plus,
  RotateCw,
  Search,
  ShieldAlert,
  SlidersHorizontal,
  Sparkles,
  Trash2,
} from 'lucide-react'
import { ApplicationGlyph, DomainGlyph, InvitationGlyph, LicenseGlyph, UsersGlyph } from '../components/icons'
import { apiDelete, apiPatch, apiPost, IS_BACKEND } from '../api/client'
import { pct } from '../lib/format'
import { useTenant } from '../lib/tenant'
import { useData, useTenantApplications, useTenantDomains, useTenantInvitations, useTenantLicenses, useTenantUsers } from '../lib/data'
import { useToast } from '../lib/toast'
import { useAuth } from '../lib/auth'
import { Badge, Card, CardHeader, KpiCard, Modal, PageHeader, ProgressBar } from '../components/ui'
import { ChartCard, SkuBarChart } from '../components/charts'

export function LicensingPage() {
  const { current } = useTenant()
  const { canWrite } = useAuth()
  const { refresh: refreshTenants } = useData()
  const { licenses, error: licensesError, refresh: refreshLicenses } = useTenantLicenses(current.id)
  const [assignOpen, setAssignOpen] = useState(false)
  const [assignQuery, setAssignQuery] = useState('')
  const [assignPage, setAssignPage] = useState(1)
  const [scopeOpen, setScopeOpen] = useState(false)
  const [scopeSelection, setScopeSelection] = useState<string[]>([])
  const { users, loading: usersLoading, error: usersError, meta: usersMeta } = useTenantUsers(current.id, {
    page: assignPage,
    size: 50,
    q: assignQuery,
  })
  const { push } = useToast()
  const [selectedUserId, setSelectedUserId] = useState('')
  const [selectedSkuId, setSelectedSkuId] = useState('')
  const [busy, setBusy] = useState(false)
  const licenseOptions = licenses.map((sku) => ({ id: sku.skuId ?? sku.id, name: sku.name }))
  const scopedSkuIds = current.licenseUsageSkuIds ?? []
  const includedLicenses = scopedSkuIds.length
    ? licenses.filter((sku) => scopedSkuIds.includes(sku.skuId ?? sku.id))
    : licenses
  const total = includedLicenses.reduce((sum, sku) => sum + sku.total, 0)
  const assigned = includedLicenses.reduce((sum, sku) => sum + sku.assigned, 0)
  const available = total - assigned
  const usersPageCount = Math.max(1, Math.ceil(usersMeta.total / 50))
  const currentUsersPage = Math.min(assignPage, usersPageCount)

  useEffect(() => {
    if (!assignOpen) return
    if (!users.some((user) => user.id === selectedUserId)) setSelectedUserId(users[0]?.id ?? '')
  }, [assignOpen, selectedUserId, users])

  useEffect(() => {
    if (assignPage > usersPageCount) setAssignPage(usersPageCount)
  }, [assignPage, usersPageCount])

  const openAssign = () => {
    setAssignQuery('')
    setAssignPage(1)
    setSelectedUserId(users[0]?.id ?? '')
    setSelectedSkuId(licenseOptions[0]?.id ?? '')
    setAssignOpen(true)
  }

  const openScope = () => {
    setScopeSelection(scopedSkuIds.length ? scopedSkuIds : licenses.map((sku) => sku.skuId ?? sku.id))
    setScopeOpen(true)
  }

  const toggleScopeSku = (skuId: string) => {
    setScopeSelection((selected) => selected.includes(skuId)
      ? selected.filter((id) => id !== skuId)
      : [...selected, skuId])
  }

  const saveScope = async () => {
    if (!scopeSelection.length) {
      push({ title: 'Select at least one license', detail: 'The usage scope cannot be empty.', tone: 'danger' })
      return
    }
    const allIds = licenses.map((sku) => sku.skuId ?? sku.id)
    const normalized = scopeSelection.length === allIds.length && allIds.every((id) => scopeSelection.includes(id))
      ? []
      : scopeSelection
    setBusy(true)
    try {
      await apiPatch(`/tenants/${current.id}/license-scope`, { licenseUsageSkuIds: normalized })
      try {
        await apiPost(`/tenants/${current.id}/sync`)
      } catch (err) {
        push({ title: 'Scope saved', detail: 'Usage scope was saved, but the metric refresh failed. Try Sync again.', tone: 'info' })
      }
      await refreshLicenses()
      await refreshTenants()
      setScopeOpen(false)
      push({ title: 'License usage scope saved', detail: normalized.length ? `${normalized.length} of ${allIds.length} SKUs are included.` : 'All licenses are included.' })
    } catch (err) {
      push({ title: 'Scope update failed', detail: err instanceof Error ? err.message : 'The backend rejected the license scope.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  const exportLicenses = () => {
    const header = ['sku', 'code', 'skuPartNumber', 'skuId', 'status', 'total', 'assigned', 'available', 'utilizationPercent']
    const lines = [header.join(',')]
    for (const sku of licenses) {
      const values = [sku.name, sku.code ?? '', sku.skuPartNumber ?? '', sku.skuId ?? sku.id, sku.status, sku.total, sku.assigned, Math.max(0, sku.total - sku.assigned), pct(sku.assigned, sku.total)]
      lines.push(values.map((value) => `"${String(value ?? '').replace(/"/g, '""')}"`).join(','))
    }
    const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = 'o365-licenses.csv'
    link.click()
    URL.revokeObjectURL(link.href)
  }

  const assignLicense = async () => {
    if (!selectedUserId || !selectedSkuId) return
    setBusy(true)
    try {
      if (IS_BACKEND) {
        await apiPost(`/tenants/${current.id}/licenses/assign`, { userId: selectedUserId, add: [selectedSkuId], remove: [] })
        await refreshLicenses()
      }
      push({ title: 'License assigned', detail: 'The SKU was added to the selected user.' })
      setAssignOpen(false)
    } catch (err) {
      push({ title: 'License assignment failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Licensing"
        title="License overview"
        description="Seat capacity and utilization for the current tenant."
        actions={
          <>
            <button className="btn btn-secondary btn-sm" onClick={openScope} disabled={!canWrite || !licenses.length} title={!canWrite ? 'Read-only role' : 'Choose which licenses count toward usage totals'}><SlidersHorizontal size={15} /> Usage scope</button>
            <button className="btn btn-secondary btn-sm" onClick={exportLicenses} disabled={!licenses.length}><Download size={15} /> Export</button>
            <button className="btn btn-primary btn-sm" onClick={openAssign} disabled={!canWrite || !licenseOptions.length || !users.length} title={!canWrite ? 'Read-only role' : !users.length ? 'No users available' : 'Assign a license to a user'}><Plus size={15} /> Assign licenses</button>
          </>
        }
      />
      {licensesError ? <div className="inline-empty">{licensesError}</div> : null}
      <div className="kpi-grid kpi-grid-4">
        <KpiCard label="Total seats" value={total.toLocaleString()} delta={scopedSkuIds.length ? `${includedLicenses.length} of ${licenses.length} SKUs` : 'All licenses'} tone="neutral" icon={<LicenseGlyph size={17} />} />
        <KpiCard label="Assigned" value={assigned.toLocaleString()} delta={`${pct(assigned, total)}% utilized`} tone="positive" icon={<UsersGlyph size={17} />} />
        <KpiCard label="Available" value={available.toLocaleString()} delta={total ? `${pct(available, total)}% headroom` : 'No seats'} tone="warning" icon={<Sparkles size={17} />} />
        <KpiCard label="Expiring soon" value="Unknown" delta="Not available from Graph" tone="neutral" icon={<ShieldAlert size={17} />} />
      </div>
      <div className="dashboard-grid">
        <ChartCard className="span-7" title="Seat allocation by SKU" description="Assigned vs available seats" action={<Badge tone="warning">{pct(assigned, total)}% utilized</Badge>}>
          <SkuBarChart skus={includedLicenses} />
        </ChartCard>
        <Card className="span-5">
          <CardHeader title="Optimization opportunities" description="Not available from current Graph data" action={<Badge tone="neutral">No data</Badge>} />
          <div className="inline-empty">License optimization requires seat usage and sign-in activity data, which is not available from the current Graph queries.</div>
        </Card>
        <Card className="span-12">
          <CardHeader title="Subscriptions" description="All license SKUs in the active tenant; usage totals use the selected scope." action={<Badge tone="neutral">{licenses.length} SKUs</Badge>} />
          <div className="table-wrap">
            <table className="data-table">
              <thead><tr><th>SKU</th><th>Status</th><th className="num">Total</th><th className="num">Assigned</th><th className="num">Available</th><th>Utilization</th><th /></tr></thead>
              <tbody>
                {licenses.map((sku) => {
                  const used = pct(sku.assigned, sku.total)
                  const code = sku.code && sku.code !== sku.skuPartNumber
                    ? `${sku.code}${sku.skuPartNumber ? ` · ${sku.skuPartNumber}` : ''}`
                    : sku.code ?? sku.skuPartNumber ?? sku.id
                  const included = !scopedSkuIds.length || scopedSkuIds.includes(sku.skuId ?? sku.id)
                  return (
                    <tr key={sku.id}>
                      <td><strong>{sku.name}</strong><span className="cell-sub mono">{code}</span>{scopedSkuIds.length ? <Badge tone={included ? 'success' : 'neutral'}>{included ? 'Included' : 'Excluded'}</Badge> : null}</td>
                      <td><Badge tone={sku.status === 'Enabled' ? 'success' : sku.status === 'Warning' ? 'warning' : 'neutral'} dot>{sku.status}</Badge></td>
                      <td className="num">{sku.total.toLocaleString()}</td>
                      <td className="num">{sku.assigned.toLocaleString()}</td>
                      <td className="num">{Math.max(0, sku.total - sku.assigned).toLocaleString()}</td>
                      <td><div className="util-cell"><ProgressBar value={used} tone={used > 95 ? 'danger' : 'brand'} /><span>{used}%</span></div></td>
                      <td><Link className="btn btn-ghost btn-xs" to={`/t/${current.id}/users?license=${encodeURIComponent(sku.skuId ?? sku.id)}`}>View users <ArrowRight size={13} /></Link></td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </Card>
      </div>

      <Modal
        open={assignOpen}
        title="Assign license"
        onClose={() => setAssignOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setAssignOpen(false)} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={assignLicense} disabled={busy || !selectedUserId || !selectedSkuId}>
              {busy ? 'Assigning…' : 'Assign license'}
            </button>
          </>
        }
      >
        <p className="modal-copy">Add one SKU to a user. The user's existing licenses are preserved.</p>
        <label className="field field-full">
          <span>Search users</span>
          <div className="search-box">
            <Search size={15} />
            <input value={assignQuery} onChange={(event) => { setAssignQuery(event.target.value); setAssignPage(1) }} placeholder="Search name or UPN..." />
          </div>
        </label>
        {usersLoading ? <div className="inline-empty">Loading users…</div> : null}
        {!usersLoading && usersError ? <div className="inline-empty">{usersError}</div> : null}
        {!usersLoading && !usersError ? (
          <>
            <label className="field field-full">
              <span>User</span>
              <select value={selectedUserId} onChange={(event) => setSelectedUserId(event.target.value)}>
                {users.map((user) => <option key={user.id} value={user.id}>{user.name} · {user.upn}</option>)}
              </select>
            </label>
            <div className="table-footer">
              <span>{usersMeta.total} users · page {currentUsersPage} of {usersPageCount}</span>
              <div className="pagination">
                <button className="btn btn-secondary btn-sm" disabled={currentUsersPage === 1} onClick={() => setAssignPage(Math.max(1, currentUsersPage - 1))}>Previous</button>
                <button className="btn btn-secondary btn-sm" disabled={currentUsersPage === usersPageCount} onClick={() => setAssignPage(Math.min(usersPageCount, currentUsersPage + 1))}>Next</button>
              </div>
            </div>
          </>
        ) : null}
        <label className="field field-full">
          <span>License SKU</span>
          <select value={selectedSkuId} onChange={(event) => setSelectedSkuId(event.target.value)}>
            {licenseOptions.map((option) => <option key={option.id} value={option.id}>{option.name}</option>)}
          </select>
        </label>
      </Modal>

      <Modal
        open={scopeOpen}
        title="License usage scope"
        onClose={() => setScopeOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setScopeOpen(false)} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={saveScope} disabled={busy || !scopeSelection.length}>
              {busy ? 'Saving…' : 'Save scope'}
            </button>
          </>
        }
      >
        <p className="modal-copy">Only selected licenses count toward license usage totals. Selecting all licenses keeps the default scope, including future SKUs.</p>
        <div className="scope-list">
          {licenses.map((sku) => {
            const id = sku.skuId ?? sku.id
            const code = sku.code ?? sku.skuPartNumber ?? id
            return (
              <label className="scope-row" key={id}>
                <input type="checkbox" checked={scopeSelection.includes(id)} onChange={() => toggleScopeSku(id)} />
                <span><strong>{sku.name}</strong><small>{code}</small></span>
              </label>
            )
          })}
        </div>
        <div className="drawer-actions">
          <button className="btn btn-ghost btn-sm" type="button" onClick={() => setScopeSelection(licenses.map((sku) => sku.skuId ?? sku.id))}>Select all</button>
        </div>
      </Modal>
    </>
  )
}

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

export function ApplicationsPage() {
  const { current } = useTenant()
  const { canWrite, isAdmin } = useAuth()
  const { applications, loading: applicationsLoading, error: applicationsError, refresh } = useTenantApplications(current.id)
  const { push } = useToast()
  const [secretApp, setSecretApp] = useState<(typeof applications)[number] | null>(null)
  const [secretName, setSecretName] = useState('')
  const [secretEnd, setSecretEnd] = useState('2099-12-31')
  const [newSecret, setNewSecret] = useState<{ secretText: string; displayName: string; endDateTime: string } | null>(null)
  const [secretBusy, setSecretBusy] = useState(false)
  const [createOpen, setCreateOpen] = useState(false)
  const [createName, setCreateName] = useState('')
  const [createdApp, setCreatedApp] = useState<{ secretText: string; displayName: string; endDateTime: string; appId: string } | null>(null)
  const [createBusy, setCreateBusy] = useState(false)
  const [rotateBusy, setRotateBusy] = useState('')
  const [credentialsApp, setCredentialsApp] = useState<(typeof applications)[number] | null>(null)

  const secretLabel = (app: (typeof applications)[number]) => {
    if (app.secretKnown === false) return { tone: 'neutral' as const, text: 'Unknown' }
    if (app.secretKnown === true && (app.secretEndDate === null || app.secretEndDate === undefined)) return { tone: 'danger' as const, text: 'No secret' }
    if (app.secretDays < 0) return { tone: 'danger' as const, text: `${Math.abs(app.secretDays)}d expired` }
    if (app.secretEndDate && app.secretDays > 365) return { tone: 'neutral' as const, text: app.secretEndDate.slice(0, 10) }
    return { tone: app.secretDays < 30 ? 'warning' as const : 'success' as const, text: `${app.secretDays} days` }
  }

  const validate = async () => {
    if (!IS_BACKEND) return
    try {
      const result = await apiPost<{ data: { displayName: string; primaryDomain: string } }>(`/tenants/${current.id}/validate`)
      push({ title: 'Credentials valid', detail: `${result.data.displayName} · ${result.data.primaryDomain}` })
      await refresh()
    } catch (err) {
      push({ title: 'Validation failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    }
  }

  const openAddSecret = (app: (typeof applications)[number]) => {
    setSecretApp(app)
    setSecretName(`o365-${app.name}-${new Date().toISOString().slice(0, 10)}`)
    setSecretEnd('2099-12-31')
    setNewSecret(null)
  }

  const closeAddSecret = () => {
    setSecretApp(null)
    setNewSecret(null)
    setSecretName('')
  }

  const addSecret = async () => {
    if (!secretApp || !IS_BACKEND || !secretEnd) return
    setSecretBusy(true)
    try {
      const result = await apiPost<{ data: { secretText: string; displayName: string; endDateTime: string } }>(
        `/tenants/${current.id}/applications/${secretApp.appId}/add-secret`,
        { displayName: secretName, endDateTime: `${secretEnd}T00:00:00Z` },
      )
      setNewSecret(result.data)
      push({ title: 'Client secret added', detail: 'Copy it now; it will not be shown again.' })
      await refresh()
    } catch (err) {
      push({ title: 'Add secret failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setSecretBusy(false)
    }
  }

  const copySecret = async () => {
    if (!newSecret) return
    try {
      await navigator.clipboard.writeText(newSecret.secretText)
      push({ title: 'Secret copied', detail: 'Store it in your secret manager immediately.' })
    } catch {
      push({ title: 'Copy failed', detail: 'Select and copy the value manually.', tone: 'danger' })
    }
  }

  const createApplication = async () => {
    if (!IS_BACKEND || !createName.trim()) return
    setCreateBusy(true)
    try {
      const result = await apiPost<{ data: { secretText: string; displayName: string; endDateTime: string; appId: string } }>(
        `/tenants/${current.id}/applications`,
        { displayName: createName.trim() },
      )
      setCreatedApp(result.data)
      push({ title: 'Application created', detail: 'Copy the initial secret now; it will not be shown again.' })
      await refresh()
    } catch (err) {
      push({ title: 'Create application failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setCreateBusy(false)
    }
  }

  const closeCreate = () => {
    setCreateOpen(false)
    setCreatedApp(null)
    setCreateName('')
  }

  const copyCreatedSecret = async () => {
    if (!createdApp) return
    try {
      await navigator.clipboard.writeText(createdApp.secretText)
      push({ title: 'Secret copied', detail: 'Store it in your secret manager immediately.' })
    } catch {
      push({ title: 'Copy failed', detail: 'Select and copy the value manually.', tone: 'danger' })
    }
  }

  const deleteApplication = async (app: (typeof applications)[number]) => {
    if (!IS_BACKEND || app.configuredApp) return
    if (!window.confirm(`Delete application ${app.name}? This cannot be undone.`)) return
    try {
      await apiDelete(`/tenants/${current.id}/applications/${app.appId}`)
      push({ title: 'Application deleted', detail: app.name, tone: 'danger' })
      setCredentialsApp(null)
      await refresh()
    } catch (err) {
      push({ title: 'Delete application failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    }
  }

  const deleteCredential = async (app: (typeof applications)[number], keyId: string) => {
    if (!IS_BACKEND || app.configuredApp) return
    if (!window.confirm('Delete this client secret? Any integration using it will stop working.')) return
    try {
      await apiDelete(`/tenants/${current.id}/applications/${app.appId}/secrets/${keyId}`)
      push({ title: 'Credential deleted', detail: keyId, tone: 'danger' })
      setCredentialsApp(null)
      await refresh()
    } catch (err) {
      push({ title: 'Delete credential failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    }
  }

  const rotate = async (app: (typeof applications)[number]) => {
    if (!IS_BACKEND || rotateBusy) return
    if (!window.confirm(`Rotate a new client secret for ${app.name}? The new secret will replace the stored tenant credential.`)) return
    setRotateBusy(app.appId)
    try {
      const result = await apiPost<{ data: { secretText: string; secretEndDate: string } }>(`/tenants/${current.id}/applications/${app.appId}/rotate-secret`)
      setSecretApp(app)
      setNewSecret({
        secretText: result.data.secretText,
        displayName: `Rotated secret for ${app.name}`,
        endDateTime: result.data.secretEndDate,
      })
      push({ title: 'Secret rotated', detail: 'Copy the new secret now.' })
      await refresh()
    } catch (err) {
      push({ title: 'Secret rotation failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
    } finally {
      setRotateBusy('')
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Applications"
        title="App registrations"
        description={`App registrations and credential state returned by Microsoft Graph for ${current.name}.`}
        actions={
          <>
            <a className="btn btn-secondary btn-sm" href="https://entra.microsoft.com/#view/Microsoft_AAD_RegisteredApps/ApplicationsListBlade" target="_blank" rel="noreferrer">Open Entra</a>
            <button className="btn btn-primary btn-sm" onClick={() => setCreateOpen(true)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><Plus size={14} /> Create app</button>
          </>
        }
      />
      {applicationsLoading ? <div className="inline-empty">Loading applications…</div> : null}
      {!applicationsLoading && applicationsError ? <div className="inline-empty">{applicationsError}</div> : null}
      <div className="app-grid">
        {applications.map((app) => {
          const secret = secretLabel(app)
          return (
            <Card className="app-card app-card-lg" key={app.appId}>
              <div className="app-card-head">
                <div className="entity-cell">
                  <span className="icon-tile"><ApplicationGlyph size={16} /></span>
                  <div><strong>{app.name}</strong><span className="mono">{app.appId.slice(0, 13)}…</span></div>
                </div>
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
                {app.permissionsKnown === false ? (
                  <span title={app.permissionCheckError}><Badge tone="neutral"><CheckCircle2 size={11} /> Permission diff unavailable</Badge></span>
                ) : app.missing ? (
                  <Badge tone="warning"><CheckCircle2 size={11} /> {app.missing} permission{app.missing === 1 ? '' : 's'} missing</Badge>
                ) : (
                  <Badge tone="success"><CheckCircle2 size={11} /> All required permissions</Badge>
                )}
              </div>
              <div className="app-card-actions">
                {app.configuredApp ? <button className="btn btn-secondary btn-sm" onClick={validate} disabled={!canWrite} title={canWrite ? "Validate the stored tenant credentials, not this application's permissions" : 'Read-only role'}><RotateCw size={14} /> Validate tenant</button> : null}
                <button className="btn btn-secondary btn-sm" onClick={() => openAddSecret(app)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><Plus size={14} /> Add secret</button>
                <button className="btn btn-secondary btn-sm" onClick={() => void rotate(app)} disabled={!isAdmin || Boolean(rotateBusy)} title={isAdmin ? undefined : 'Administrator role required'}><KeyRound size={14} /> Rotate secret</button>
                <button className="btn btn-secondary btn-sm" onClick={() => setCredentialsApp(app)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><KeyRound size={14} /> Secrets</button>
                {!app.configuredApp ? <button className="btn btn-danger btn-sm" onClick={() => void deleteApplication(app)} disabled={!isAdmin} title={isAdmin ? 'Delete this application registration' : 'Administrator role required'}><Trash2 size={14} /> Delete app</button> : null}
              </div>
            </Card>
          )
        })}
      </div>
      {!applicationsLoading && !applicationsError && !applications.length ? <div className="inline-empty">No applications returned. Check the Application.Read.All permission for this tenant.</div> : null}

      <Modal
        open={Boolean(secretApp)}
        title={newSecret ? 'New client secret' : `Add secret to ${secretApp?.name ?? 'application'}`}
        onClose={closeAddSecret}
        footer={
          newSecret ? (
            <button className="btn btn-primary btn-sm" onClick={closeAddSecret}>Done</button>
          ) : (
            <>
              <button className="btn btn-secondary btn-sm" onClick={closeAddSecret} disabled={secretBusy}>Cancel</button>
              <button className="btn btn-primary btn-sm" onClick={addSecret} disabled={secretBusy || !secretName.trim() || !secretEnd}>
                {secretBusy ? 'Adding…' : 'Add secret'}
              </button>
            </>
          )
        }
      >
        {newSecret ? (
          <>
            <div className="danger-note">Copy this secret now. It will not be shown again and is not stored by O365 Admin.</div>
            <label className="field field-full">
              <span>Client secret value</span>
              <input className="mono" value={newSecret.secretText} readOnly onFocus={(event) => event.target.select()} />
            </label>
            <div className="app-card-actions">
              <button className="btn btn-secondary btn-sm" onClick={copySecret}><Copy size={14} /> Copy secret</button>
            </div>
            <p className="form-help">Name: {newSecret.displayName} · Expires: {newSecret.endDateTime}</p>
          </>
        ) : (
          <>
            <p className="modal-copy">Create an additional password credential without replacing the tenant's stored secret. The new secret can be used by another integration.</p>
            <label className="field field-full">
              <span>Secret name</span>
              <input value={secretName} onChange={(event) => setSecretName(event.target.value)} />
            </label>
            <label className="field field-full">
              <span>Expiry date</span>
              <input type="date" value={secretEnd} onChange={(event) => setSecretEnd(event.target.value)} />
            </label>
            <p className="form-help">Requires Application.ReadWrite.All. The secret value is returned once.</p>
          </>
        )}
      </Modal>

      <Modal
        open={createOpen}
        title={createdApp ? 'Application created' : 'Create application'}
        onClose={closeCreate}
        footer={
          createdApp ? (
            <button className="btn btn-primary btn-sm" onClick={closeCreate}>Done</button>
          ) : (
            <>
              <button className="btn btn-secondary btn-sm" onClick={closeCreate} disabled={createBusy}>Cancel</button>
              <button className="btn btn-primary btn-sm" onClick={createApplication} disabled={createBusy || !createName.trim()}>
                {createBusy ? 'Creating…' : 'Create application'}
              </button>
            </>
          )
        }
      >
        {createdApp ? (
          <>
            <div className="danger-note">Copy the initial client secret now. It will not be shown again.</div>
            <label className="field field-full"><span>Application ID</span><input className="mono" value={createdApp.appId} readOnly /></label>
            <label className="field field-full"><span>Client secret value</span><input className="mono" value={createdApp.secretText} readOnly onFocus={(event) => event.target.select()} /></label>
            <div className="app-card-actions"><button className="btn btn-secondary btn-sm" onClick={copyCreatedSecret}><Copy size={14} /> Copy secret</button></div>
            <p className="form-help">Expires: {createdApp.endDateTime}</p>
          </>
        ) : (
          <>
            <p className="modal-copy">Create a new application registration with one initial client secret. The secret is returned once.</p>
            <label className="field field-full"><span>Display name</span><input value={createName} onChange={(event) => setCreateName(event.target.value)} placeholder="My integration" autoFocus /></label>
            <p className="form-help">Requires Application.ReadWrite.All and step-up verification. The new app is not set as the tenant credential.</p>
          </>
        )}
      </Modal>

      <Modal
        open={Boolean(credentialsApp)}
        title={credentialsApp ? `Secrets for ${credentialsApp.name}` : 'Application secrets'}
        onClose={() => setCredentialsApp(null)}
        footer={<button className="btn btn-secondary btn-sm" onClick={() => setCredentialsApp(null)}>Close</button>}
      >
        {credentialsApp ? (
          <>
            {credentialsApp.configuredApp ? <div className="danger-note">This is the configured tenant application. Secret deletion is blocked here to avoid breaking the tenant connection; use Rotate secret instead.</div> : null}
            <div className="table-wrap">
              <table className="data-table">
                <thead><tr><th>Name</th><th>Key ID</th><th>Expires</th><th /></tr></thead>
                <tbody>
                  {(credentialsApp.credentials ?? []).map((credential) => (
                    <tr key={credential.keyId}>
                      <td>{credential.displayName || '—'}</td>
                      <td className="mono">{credential.keyId}</td>
                      <td>{credential.endDateTime || '—'}</td>
                      <td>
                        <button className="btn btn-ghost btn-xs text-danger" disabled={credentialsApp.configuredApp} onClick={() => void deleteCredential(credentialsApp, credential.keyId)}><Trash2 size={13} /> Delete</button>
                      </td>
                    </tr>
                  ))}
                  {!credentialsApp.credentials?.length ? <tr><td colSpan={4}><div className="inline-empty">No password credentials returned.</div></td></tr> : null}
                </tbody>
              </table>
            </div>
          </>
        ) : null}
      </Modal>
    </>
  )
}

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
