import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { ArrowRight, Download, Plus, Search, ShieldAlert, SlidersHorizontal, Sparkles } from 'lucide-react'
import { LicenseGlyph, UsersGlyph } from '../components/icons'
import { apiPatch, apiPost, IS_BACKEND } from '../api/client'
import { pct } from '../lib/format'
import { useTenant } from '../lib/tenant'
import { exportCsv } from '../lib/safe'
import { useData, useTenantLicenses, useTenantUsers } from '../lib/data'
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
    exportCsv(
      'o365-licenses.csv',
      ['sku', 'code', 'skuPartNumber', 'skuId', 'status', 'total', 'assigned', 'available', 'utilizationPercent'],
      licenses.map((sku) => [sku.name, sku.code ?? '', sku.skuPartNumber ?? '', sku.skuId ?? sku.id, sku.status, sku.total, sku.assigned, Math.max(0, sku.total - sku.assigned), pct(sku.assigned, sku.total)]),
    )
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

