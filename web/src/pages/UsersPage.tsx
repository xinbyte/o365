import { useEffect, useState, type ChangeEvent, type FormEvent } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  ChevronLeft,
  ChevronRight,
  Columns3,
  Download,
  Mail,
  MoreHorizontal,
  Plus,
  Search,
  ShieldCheck,
  Trash2,
  UserCog,
  UserX,
  Users as UsersIcon,
  X,
} from 'lucide-react'
import type { User, UserStatus } from '../types'
import { apiPatch, apiPost, IS_BACKEND } from '../api/client'
import { useTenant } from '../lib/tenant'
import { useAuditEvents, useSettings, useTenantLicenses, useTenantUsers } from '../lib/data'
import PrivilegedUsersCard from '../components/PrivilegedUsersCard'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import {
  Avatar,
  Badge,
  Card,
  Drawer,
  EmptyState,
  LicenseChip,
  Modal,
  PageHeader,
  Tabs,
} from '../components/ui'
import { classNames } from '../lib/format'

type DrawerTab = 'overview' | 'profile' | 'roles' | 'licenses' | 'activity'
type ColumnKey = 'licenses' | 'role' | 'location' | 'lastSignIn'

const columnLabels: Record<ColumnKey, string> = {
  licenses: 'Licenses',
  role: 'Admin role',
  location: 'Location',
  lastSignIn: 'Last sign-in',
}

const defaultRoleOptions = ['Global Administrator']
const pageSizeOptions = [10, 25, 50, 100]

function formatLastSignIn(value: string) {
  if (!value || value === '—' || value === 'Never') return value || '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString()
}

export default function UsersPage() {
  const { tenantId } = useParams()
  const navigate = useNavigate()
  const { tenants, current, setCurrentId, activateTenant } = useTenant()
  const { user, canWrite } = useAuth()
  const isDemo = user?.mode === 'demo'
  const { push } = useToast()
  const [searchParams, setSearchParams] = useSearchParams()
  const tenant = tenants.find((item) => item.id === tenantId) ?? current
  const tenantLicenses = useTenantLicenses(tenant.id)
  const { settings } = useSettings()
  const configuredRoles = (settings?.items ?? [])
    .filter((item) => item.key.startsWith('SEARCH_ROLE_') && item.value.trim() && item.decode)
    .map((item) => item.decode)
  const roleOptions = Array.from(new Set([...defaultRoleOptions, ...configuredRoles]))

  const requestedPageSize = Number(searchParams.get('size') ?? '50')
  const pageSize = pageSizeOptions.includes(requestedPageSize) ? requestedPageSize : 50
  const page = Math.max(1, Number(searchParams.get('page') ?? '1') || 1)
  const query = searchParams.get('q') ?? ''
  const status = (searchParams.get('status') as 'all' | UserStatus) ?? 'all'
  const license = searchParams.get('license') ?? 'all'
  const role = searchParams.get('role') ?? 'all'
  const licenseOptions = tenantLicenses.licenses.map((sku) => ({ id: sku.skuId ?? sku.id, name: sku.name }))

  const { users: tenantUsers, setUsers, loading: loadingUsers, error: usersError, meta, refresh: refreshUsers } = useTenantUsers(tenant.id, {
    page,
    size: pageSize,
    q: query,
    status: status === 'all' ? '' : status,
    role: role === 'all' ? '' : role,
    license: license === 'all' ? '' : license,
  })

  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [columnsOpen, setColumnsOpen] = useState(false)
  const [visibleColumns, setVisibleColumns] = useState<Record<ColumnKey, boolean>>({
    licenses: true,
    role: true,
    location: true,
    lastSignIn: true,
  })
  const [drawerUserId, setDrawerUserId] = useState<string | null>(null)
  const [drawerTab, setDrawerTab] = useState<DrawerTab>('overview')
  const [createOpen, setCreateOpen] = useState(false)
  const [deleteOpen, setDeleteOpen] = useState(false)
  const [bulkLicenseOpen, setBulkLicenseOpen] = useState(false)
  const [bulkLicenseId, setBulkLicenseId] = useState('')
  const [licenseBusy, setLicenseBusy] = useState(false)
  const [roleBusy, setRoleBusy] = useState(false)

  useEffect(() => {
    if (current.id !== tenant.id) setCurrentId(tenant.id)
  }, [tenant.id, current.id])

  const pageCount = Math.max(1, Math.ceil(meta.total / pageSize))
  const currentPage = Math.min(page, pageCount)
  const pageRows = tenantUsers
  const selectedUsers = tenantUsers.filter((user) => selected.has(user.id))
  const drawerUser = tenantUsers.find((user) => user.id === drawerUserId) ?? null
  const allVisibleSelected = pageRows.length > 0 && pageRows.every((user) => selected.has(user.id))

  const updateParam = (key: string, value: string, resetPage = true) => {
    const next = new URLSearchParams(searchParams)
    if (!value || value === 'all') next.delete(key)
    else next.set(key, value)
    if (resetPage) next.delete('page')
    setSearchParams(next, { replace: true })
    if (resetPage) setSelected(new Set())
  }

  const goToPage = (nextPage: number) => {
    const next = new URLSearchParams(searchParams)
    if (nextPage <= 1) next.delete('page')
    else next.set('page', String(nextPage))
    setSearchParams(next, { replace: true })
    setSelected(new Set())
  }

  const toggleSelected = (id: string) => {
    setSelected((currentSet) => {
      const next = new Set(currentSet)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  const updateStatus = async (ids: string[], nextStatus: UserStatus) => {
    if (IS_BACKEND) {
      try {
        await Promise.all(ids.map((id) => apiPatch(`/tenants/${tenant.id}/users/${id}`, { status: nextStatus })))
        await refreshUsers()
      } catch {
        push({ title: 'Update failed', detail: 'The backend rejected the status change.', tone: 'danger' })
        return
      }
    } else {
      setUsers((current) => current.map((item) => (ids.includes(item.id) ? { ...item, status: nextStatus } : item)))
    }
    setSelected(new Set())
    push({ title: `${ids.length} user${ids.length === 1 ? '' : 's'} updated`, detail: `Status set to ${nextStatus}.` })
  }

  const deleteUsers = async () => {
    const ids = [...selected]
    if (IS_BACKEND) {
      try {
        await apiPost(`/tenants/${tenant.id}/jobs`, { type: 'user.delete', userIds: ids })
        window.setTimeout(() => { void refreshUsers() }, 1500)
      } catch {
        push({ title: 'Delete failed', detail: 'The backend rejected the delete job.', tone: 'danger' })
        return
      }
    } else {
      setUsers((current) => current.filter((item) => !ids.includes(item.id)))
    }
    setSelected(new Set())
    setDeleteOpen(false)
    push({ title: `${ids.length} user${ids.length === 1 ? '' : 's'} queued for deletion`, detail: 'Track progress in Operations → Job Center.', tone: 'danger' })
  }

  const assignLicenses = async (ids: string[], skuId: string) => {
    setLicenseBusy(true)
    try {
      if (IS_BACKEND) {
        await Promise.all(ids.map((id) => apiPost(`/tenants/${tenant.id}/licenses/assign`, { userId: id, add: [skuId], remove: [] })))
        await refreshUsers()
      } else {
        const name = licenseOptions.find((option) => option.id === skuId)?.name ?? skuId
        setUsers((current) => current.map((item) => ids.includes(item.id) ? {
          ...item,
          licenses: item.licenses.includes(name) ? item.licenses : [...item.licenses, name],
          licenseIds: [...(item.licenseIds ?? []), skuId],
        } : item))
      }
      push({ title: 'Licenses assigned', detail: `${ids.length} user${ids.length === 1 ? '' : 's'} updated.` })
      return true
    } catch (err) {
      push({ title: 'License assignment failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
      return false
    } finally {
      setLicenseBusy(false)
    }
  }

  const removeLicense = async (userId: string, skuId: string) => {
    setLicenseBusy(true)
    try {
      if (IS_BACKEND) {
        await apiPost(`/tenants/${tenant.id}/licenses/assign`, { userId, add: [], remove: [skuId] })
        await refreshUsers()
      } else {
        setUsers((current) => current.map((item) => item.id === userId ? {
          ...item,
          licenses: item.licenses.filter((name) => licenseOptions.find((option) => option.id === skuId)?.name !== name),
          licenseIds: (item.licenseIds ?? []).filter((id) => id !== skuId),
        } : item))
      }
      push({ title: 'License removed', detail: 'The license assignment was removed.' })
      return true
    } catch (err) {
      push({ title: 'License removal failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
      return false
    } finally {
      setLicenseBusy(false)
    }
  }

  const changeRole = async (userId: string, nextRole: string) => {
    setRoleBusy(true)
    try {
      if (IS_BACKEND) {
        await apiPatch(`/tenants/${tenant.id}/users/${userId}`, { role: nextRole })
        await refreshUsers()
      } else {
        setUsers((current) => current.map((item) => item.id === userId ? { ...item, role: nextRole } : item))
      }
      push({ title: 'Role updated', detail: nextRole === '—' ? 'All configured administrator roles were removed.' : `Role set to ${nextRole}.` })
      return true
    } catch (err) {
      push({ title: 'Role update failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the request.', tone: 'danger' })
      return false
    } finally {
      setRoleBusy(false)
    }
  }

  const saveProfile = async (userId: string, profile: Record<string, unknown>) => {
    if (IS_BACKEND) {
      try {
        await apiPatch(`/tenants/${tenant.id}/users/${userId}`, profile)
        await refreshUsers()
      } catch (err) {
        push({ title: 'Profile update failed', detail: err instanceof Error ? err.message : 'Microsoft Graph rejected the profile update.', tone: 'danger' })
        return false
      }
    } else {
      setUsers((current) => current.map((item) => item.id === userId ? { ...item, ...(profile as Partial<User>) } : item))
    }
    push({ title: 'Profile updated', detail: 'User profile fields were saved.' })
    return true
  }

  const openBulkLicense = () => {
    setBulkLicenseId(licenseOptions[0]?.id ?? '')
    setBulkLicenseOpen(true)
  }

  const applyBulkLicense = async () => {
    if (!bulkLicenseId) return
    if (IS_BACKEND) {
      try {
        await apiPost(`/tenants/${tenant.id}/jobs`, { type: 'license.assign', userIds: [...selected], add: [bulkLicenseId], remove: [] })
        window.setTimeout(() => { void refreshUsers() }, 1500)
        push({ title: 'License assignment queued', detail: 'Track progress in Operations → Job Center.' })
        setBulkLicenseOpen(false)
        setSelected(new Set())
        return
      } catch (err) {
        push({ title: 'License assignment failed', detail: err instanceof Error ? err.message : 'The backend rejected the job.', tone: 'danger' })
        return
      }
    }
    const ok = await assignLicenses([...selected], bulkLicenseId)
    if (ok) {
      setBulkLicenseOpen(false)
      setSelected(new Set())
    }
  }

  const changeTenant = async (id: string) => {
    try {
      await activateTenant(id)
      setSelected(new Set())
      const next = new URLSearchParams(searchParams)
      next.delete('page')
      navigate(`/t/${id}/users${next.toString() ? `?${next.toString()}` : ''}`)
    } catch (err) {
      push({ title: 'Tenant switch failed', detail: err instanceof Error ? err.message : 'The backend rejected the activation.', tone: 'danger' })
    }
  }

  const clearFilters = () => {
    setSearchParams(new URLSearchParams(), { replace: true })
    setSelected(new Set())
  }

  const exportUsers = () => {
    const header = ['name', 'upn', 'status', 'licenses', 'role', 'location', 'lastSignIn']
    const lines = [header.join(',')]
    for (const item of pageRows) {
      const values = [item.name, item.upn, item.status, item.licenses.join('; '), item.role, item.location, item.lastSignIn]
      lines.push(values.map((value) => `"${String(value ?? '').replace(/"/g, '""')}"`).join(','))
    }
    const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' })
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = 'o365-users.csv'
    link.click()
    URL.revokeObjectURL(link.href)
  }

  const administratorView = role === 'Global Administrator'

  return (
    <>
      <PageHeader
        eyebrow={`${tenant.name} · Identity`}
        title={administratorView ? 'Administrators' : 'Users'}
        description={administratorView
          ? `${meta.total.toLocaleString()} global administrator${meta.total === 1 ? '' : 's'} in this tenant.`
          : `${meta.total.toLocaleString()} users in this tenant. Search, filter, and act on accounts without leaving the list.`}
        actions={
          <>
            {isDemo ? <Badge tone="warning" dot>Snapshot data</Badge> : null}
            <button className="btn btn-secondary btn-sm" onClick={exportUsers} disabled={!pageRows.length}><Download size={15} /> Export</button>
            <button className="btn btn-primary btn-sm" onClick={() => setCreateOpen(true)} disabled={!canWrite} title={canWrite ? undefined : 'Read-only role'}><Plus size={15} /> Create user</button>
          </>
        }
      />

      {tenantLicenses.error ? <div className="inline-empty">{tenantLicenses.error}</div> : null}
      <div className="tenant-context-bar">
        <div className="tenant-context-left">
          <Avatar initials={tenant.initials} color={tenant.color} size="sm" />
          <strong>{tenant.name}</strong>
          <span>{tenant.domain}</span>
          <Badge tone={tenant.healthTone === 'healthy' ? 'success' : tenant.healthTone === 'warning' ? 'warning' : 'danger'} dot>{tenant.health}/100</Badge>
        </div>
        <select className="select select-compact" value={tenant.id} onChange={(event) => void changeTenant(event.target.value)} aria-label="Tenant">
          {tenants.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
        </select>
      </div>

      <Card>
        <div className="table-toolbar users-toolbar">
          <div className="search-box">
            <Search size={15} />
            <input value={query} onChange={(event) => updateParam('q', event.target.value)} placeholder="Search name or UPN..." />
            {query ? <button className="search-clear" onClick={() => updateParam('q', '')} aria-label="Clear search"><X size={13} /></button> : null}
          </div>
          <div className="filter-row">
            <select className="select" value={status} onChange={(event) => updateParam('status', event.target.value)}>
              <option value="all">All statuses</option>
              <option value="Enabled">Enabled</option>
              <option value="Disabled">Disabled</option>
              <option value="Guest">Guest</option>
            </select>
            <select className="select" value={license} onChange={(event) => updateParam('license', event.target.value)}>
              <option value="all">All licenses</option>
              {licenseOptions.map((option) => <option key={option.id} value={option.id}>{option.name}</option>)}
            </select>
            <select className="select" value={role} onChange={(event) => updateParam('role', event.target.value)}>
              <option value="all">All roles</option>
              <option value="Global Administrator">Global Administrator</option>
              <option value="User Administrator">User Administrator</option>
              <option value="Privileged Role Administrator">Privileged Role Administrator</option>
              <option value="Privileged Authentication Administrator">Privileged Authentication Administrator</option>
            </select>
            <div className="column-menu-wrap">
              <button className="btn btn-secondary btn-sm" onClick={() => setColumnsOpen((value) => !value)}><Columns3 size={14} /> Columns</button>
              {columnsOpen ? (
                <div className="column-menu">
                  {(Object.keys(columnLabels) as ColumnKey[]).map((key) => (
                    <label key={key} className="column-option">
                      <input
                        type="checkbox"
                        checked={visibleColumns[key]}
                        onChange={() => setVisibleColumns((currentColumns) => ({ ...currentColumns, [key]: !currentColumns[key] }))}
                      />
                      {columnLabels[key]}
                    </label>
                  ))}
                </div>
              ) : null}
            </div>
          </div>
        </div>

        {selectedUsers.length && canWrite ? (
          <div className="bulk-bar">
            <strong>{selectedUsers.length} selected</strong>
            <div className="bulk-actions">
              <button className="btn btn-secondary btn-sm" onClick={() => updateStatus([...selected], 'Enabled')}><ShieldCheck size={14} /> Enable</button>
              <button className="btn btn-secondary btn-sm" onClick={() => updateStatus([...selected], 'Disabled')}><UserX size={14} /> Disable</button>
              <button className="btn btn-secondary btn-sm" onClick={openBulkLicense} disabled={!licenseOptions.length} title={licenseOptions.length ? 'Assign a license to the selected users' : 'No license SKUs available'}><KeyRoundIcon /> Assign license</button>
              <button className="btn btn-danger btn-sm" onClick={() => setDeleteOpen(true)}><Trash2 size={14} /> Delete</button>
              <button className="btn btn-ghost btn-sm" onClick={() => setSelected(new Set())}>Clear</button>
            </div>
          </div>
        ) : null}

        <div className="table-wrap">
          <table className="data-table user-table">
            <thead>
              <tr>
                <th className="check-col">
                  <input
                    type="checkbox"
                    disabled={!canWrite}
                    checked={allVisibleSelected}
                    onChange={() => {
                      setSelected((currentSet) => {
                        const next = new Set(currentSet)
                        if (allVisibleSelected) pageRows.forEach((user) => next.delete(user.id))
                        else pageRows.forEach((user) => next.add(user.id))
                        return next
                      })
                    }}
                    aria-label="Select all rows on this page"
                  />
                </th>
                <th>User</th>
                <th>Status</th>
                {visibleColumns.licenses ? <th>Licenses</th> : null}
                {visibleColumns.role ? <th>Admin role</th> : null}
                {visibleColumns.location ? <th>Location</th> : null}
                {visibleColumns.lastSignIn ? <th>Last sign-in</th> : null}
                <th aria-label="Actions" />
              </tr>
            </thead>
            <tbody>
              {pageRows.map((user) => (
                <tr
                  key={user.id}
                  className={classNames('clickable-row', selected.has(user.id) && 'row-selected')}
                  onClick={() => { setDrawerUserId(user.id); setDrawerTab('overview') }}
                >
                  <td className="check-col" onClick={(event) => event.stopPropagation()}>
                    <input type="checkbox" disabled={!canWrite} checked={selected.has(user.id)} onChange={() => toggleSelected(user.id)} aria-label={`Select ${user.name}`} />
                  </td>
                  <td>
                    <div className="entity-cell">
                      <Avatar initials={user.initials} color={user.color} size="sm" />
                      <div><strong>{user.name}</strong><span>{user.upn}</span></div>
                    </div>
                  </td>
                  <td><Badge tone={user.status === 'Enabled' ? 'success' : user.status === 'Disabled' ? 'neutral' : 'warning'} dot>{user.status}</Badge></td>
                  {visibleColumns.licenses ? (
                    <td>
                      <div className="chip-row">
                        {user.licenses.slice(0, 2).map((item) => <LicenseChip key={item} name={item} />)}
                        {user.licenses.length > 2 ? <span className="chip-more">+{user.licenses.length - 2}</span> : null}
                        {!user.licenses.length ? <span className="muted">—</span> : null}
                      </div>
                    </td>
                  ) : null}
                  {visibleColumns.role ? <td>{user.role === '—' ? <span className="muted">—</span> : <Badge tone="brand">{user.role}</Badge>}</td> : null}
                  {visibleColumns.location ? <td>{user.location}</td> : null}
                  {visibleColumns.lastSignIn ? <td className="muted">{formatLastSignIn(user.lastSignIn)}</td> : null}
                  <td>
                    <button className="icon-btn icon-btn-sm" onClick={(event) => { event.stopPropagation(); setDrawerUserId(user.id) }} aria-label={`Open ${user.name}`}>
                      <MoreHorizontal size={16} />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {loadingUsers ? <div className="inline-empty">Loading users from backend…</div> : null}
        {!loadingUsers && usersError ? <div className="inline-empty">{usersError}</div> : null}
        {!loadingUsers && !usersError && !meta.total ? (
          <EmptyState
            icon={<UsersIcon size={22} />}
            title="No users match these filters"
            description="Try a different search term or clear the status, license, and role filters."
            action={<button className="btn btn-secondary btn-sm" onClick={clearFilters}>Clear filters</button>}
          />
        ) : null}

        <div className="table-footer">
          <span>{meta.total} users · page {currentPage} of {pageCount}</span>
          <div className="table-footer-actions">
            <label className="page-size">
              <span>Rows</span>
              <select className="select select-compact" value={pageSize} onChange={(event) => updateParam('size', event.target.value)} aria-label="Rows per page">
                {pageSizeOptions.map((size) => <option key={size} value={size}>{size} / page</option>)}
              </select>
            </label>
            <div className="pagination">
              <button className="icon-btn icon-btn-sm" disabled={currentPage === 1} onClick={() => goToPage(currentPage - 1)} aria-label="Previous page"><ChevronLeft size={16} /></button>
              {Array.from({ length: Math.min(5, pageCount) }, (_, index) => {
                const pageNumber = index + 1
                return <button key={pageNumber} className={classNames('page-btn', currentPage === pageNumber && 'page-btn-active')} onClick={() => goToPage(pageNumber)}>{pageNumber}</button>
              })}
              <button className="icon-btn icon-btn-sm" disabled={currentPage === pageCount} onClick={() => goToPage(currentPage + 1)} aria-label="Next page"><ChevronRight size={16} /></button>
            </div>
          </div>
        </div>
      </Card>

      {administratorView ? <PrivilegedUsersCard tenantId={tenant.id} /> : null}

      {isDemo ? (
        <div className="page-footnote">
          Users in this demo are read from ta_user_snapshot. Create, enable/disable, and delete update that table; they do not call Microsoft Graph yet.
        </div>
      ) : null}

      <UserDrawer
        user={drawerUser}
        tenantId={tenant.id}
        tab={drawerTab}
        onTab={setDrawerTab}
        onClose={() => setDrawerUserId(null)}
        licenseOptions={licenseOptions}
        licenseBusy={licenseBusy}
        roleBusy={roleBusy}
        onLicenseChange={async (target, add, remove) => {
          if (add.length) return assignLicenses([target.id], add[0])
          if (remove.length) return removeLicense(target.id, remove[0])
          return false
        }}
        roleOptions={roleOptions}
        canWrite={canWrite}
        onProfileChange={async (profile) => {
          if (!drawerUser) return false
          return saveProfile(drawerUser.id, profile)
        }}
        onRoleChange={async (nextRole) => {
          if (!drawerUser) return false
          return changeRole(drawerUser.id, nextRole)
        }}
        onStatus={(nextStatus) => {
          if (!drawerUser) return
          updateStatus([drawerUser.id], nextStatus)
        }}
        onDelete={() => {
          if (!drawerUser) return
          setSelected(new Set([drawerUser.id]))
          setDeleteOpen(true)
        }}
      />

      <CreateUserModal
        open={createOpen}
        tenantId={tenant.id}
        tenantName={tenant.name}
        domain={tenant.domain}
        licenseOptions={tenantLicenses.licenses.map((sku) => ({ id: sku.skuId ?? sku.id, name: sku.name }))}
        roleOptions={roleOptions}
        onClose={() => setCreateOpen(false)}
        onCreate={async (user, password) => {
          let created = user
          if (IS_BACKEND) {
            try {
              const result = await apiPost<{ data: User }>(`/tenants/${tenant.id}/users`, {
                name: user.name,
                upn: user.upn,
                status: user.status,
                licenses: (user.licenseIds ?? user.licenses).join(','),
                role: user.role,
                location: user.location,
                password,
              })
              created = result.data
            } catch (err) {
              push({ title: 'Create failed', detail: err instanceof Error ? err.message : 'The backend rejected the new user.', tone: 'danger' })
              return
            }
          }
          if (IS_BACKEND) await refreshUsers()
          else setUsers((current) => [created, ...current])
          setCreateOpen(false)
          if (created.warnings?.length) {
            push({ title: 'User created with warnings', detail: created.warnings.join(' '), tone: 'info' })
          } else {
            push({ title: 'User created', detail: `${created.upn} was created.` })
          }
        }}
      />

      <Modal
        open={deleteOpen}
        title={`Delete ${selectedUsers.length} user${selectedUsers.length === 1 ? '' : 's'}?`}
        onClose={() => setDeleteOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setDeleteOpen(false)}>Cancel</button>
            <button className="btn btn-danger btn-sm" onClick={deleteUsers}>Delete users</button>
          </>
        }
      >
        <p className="modal-copy">This action cannot be undone. Mailboxes and OneDrive data may be retained according to your tenant retention policy. The request will be recorded in the audit log.</p>
        <div className="danger-note"><Trash2 size={16} /> {selectedUsers.length} account{selectedUsers.length === 1 ? '' : 's'} will be deleted.</div>
      </Modal>

      <Modal
        open={bulkLicenseOpen}
        title={`Assign license to ${selectedUsers.length} user${selectedUsers.length === 1 ? '' : 's'}`}
        onClose={() => setBulkLicenseOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setBulkLicenseOpen(false)} disabled={licenseBusy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={applyBulkLicense} disabled={!bulkLicenseId || licenseBusy}>
              {licenseBusy ? 'Assigning…' : 'Assign license'}
            </button>
          </>
        }
      >
        <p className="modal-copy">The selected SKU will be added to every selected user. Existing licenses are preserved.</p>
        <label className="field field-full">
          <span>License SKU</span>
          <select value={bulkLicenseId} onChange={(event) => setBulkLicenseId(event.target.value)}>
            {licenseOptions.map((option) => <option key={option.id} value={option.id}>{option.name}</option>)}
          </select>
        </label>
      </Modal>
    </>
  )
}

function KeyRoundIcon() {
  return <ShieldCheck size={14} />
}

function UserDrawer({
  user,
  tenantId,
  tab,
  onTab,
  onClose,
  licenseOptions,
  licenseBusy,
  roleBusy,
  onLicenseChange,
  onRoleChange,
  onProfileChange,
  onStatus,
  onDelete,
  roleOptions,
  canWrite,
}: {
  user: User | null
  tenantId: string
  tab: DrawerTab
  onTab: (tab: DrawerTab) => void
  onClose: () => void
  licenseOptions: Array<{ id: string; name: string }>
  licenseBusy: boolean
  roleBusy: boolean
  roleOptions: string[]
  canWrite: boolean
  onLicenseChange: (user: User, add: string[], remove: string[]) => Promise<boolean>
  onRoleChange: (role: string) => Promise<boolean>
  onProfileChange: (profile: Record<string, unknown>) => Promise<boolean>
  onStatus: (status: UserStatus) => void
  onDelete: () => void
}) {
  if (!user) return null
  return (
    <Drawer
      open={Boolean(user)}
      title={user.name}
      subtitle={user.upn}
      onClose={onClose}
      footer={
        <>
          <button className="btn btn-secondary btn-sm" disabled={!canWrite} onClick={() => onStatus(user.status === 'Enabled' ? 'Disabled' : 'Enabled')}>
            {user.status === 'Enabled' ? <UserX size={14} /> : <ShieldCheck size={14} />}
            {user.status === 'Enabled' ? 'Disable' : 'Enable'}
          </button>
          <button className="btn btn-danger btn-sm" disabled={!canWrite} onClick={onDelete}><Trash2 size={14} /> Delete</button>
        </>
      }
    >
      <div className="drawer-profile">
        <Avatar initials={user.initials} color={user.color} size="lg" />
        <div>
          <Badge tone={user.status === 'Enabled' ? 'success' : user.status === 'Disabled' ? 'neutral' : 'warning'} dot>{user.status}</Badge>
          <p>{user.location} · Created {user.created}</p>
        </div>
      </div>
      <Tabs
        tabs={[
          { id: 'overview', label: 'Overview' },
          { id: 'profile', label: 'Profile' },
          { id: 'roles', label: 'Roles' },
          { id: 'licenses', label: 'Licenses' },
          { id: 'activity', label: 'Activity' },
        ]}
        active={tab}
        onChange={onTab}
      />
      {tab === 'overview' ? (
        <div className="drawer-section">
          <div className="detail-grid">
            <div><span>UPN</span><strong>{user.upn}</strong></div>
            <div><span>User ID</span><strong className="mono">{user.id.toUpperCase()}</strong></div>
            <div><span>Usage location</span><strong>{user.location}</strong></div>
            <div><span>Last sign-in</span><strong>{formatLastSignIn(user.lastSignIn)}</strong></div>
          </div>
          <div className="drawer-subcard">
            <div className="drawer-subhead"><strong>Risk & status</strong><Badge tone="success">No risk flags</Badge></div>
            <p>Last sign-in is shown only when Microsoft Graph returns signInActivity. MFA and conditional access data are not available. This panel does not infer account risk.</p>
          </div>
        </div>
      ) : null}
      {tab === 'profile' ? (
        <UserProfileEditor user={user} canWrite={canWrite} onSave={onProfileChange} />
      ) : null}
      {tab === 'roles' ? (
        <UserRoleEditor user={user} busy={roleBusy} roleOptions={roleOptions} canWrite={canWrite} onChange={onRoleChange} />
      ) : null}
      {tab === 'licenses' ? (
        <UserLicenseEditor user={user} options={licenseOptions} busy={licenseBusy} canWrite={canWrite} onChange={onLicenseChange} />
      ) : null}
      {tab === 'activity' ? (
        <UserActivity tenantId={tenantId} user={user} />
      ) : null}
    </Drawer>
  )
}

function UserActivity({ tenantId, user }: { tenantId: string; user: User }) {
  const { events, loading } = useAuditEvents({ tenantId, size: 50 })
  const relevant = events.filter((event) => event.target === user.upn || event.target === user.id || event.target.includes(user.upn))

  return (
    <div className="drawer-section">
      <div className="timeline">
        {relevant.length ? relevant.slice(0, 10).map((event) => (
          <div className="timeline-item" key={event.id}>
            <span className={`timeline-dot ${event.result}`} />
            <div className="timeline-main"><strong>{event.action}</strong><span>{event.detail || event.target}</span></div>
            <div className="timeline-meta"><span>{event.actor}</span><small>{event.time}</small></div>
          </div>
        )) : <div className="inline-empty">{loading ? 'Loading activity…' : 'No audit events for this user yet.'}</div>}
      </div>
    </div>
  )
}

function UserProfileEditor({
  user,
  canWrite,
  onSave,
}: {
  user: User
  canWrite: boolean
  onSave: (profile: Record<string, unknown>) => Promise<boolean>
}) {
  const [busy, setBusy] = useState(false)
  const [form, setForm] = useState({
    displayName: user.name,
    givenName: user.givenName ?? '',
    surname: user.surname ?? '',
    jobTitle: user.jobTitle ?? '',
    department: user.department ?? '',
    officeLocation: user.officeLocation ?? '',
    companyName: user.companyName ?? '',
    employeeId: user.employeeId ?? '',
    employeeType: user.employeeType ?? '',
    mobilePhone: user.mobilePhone ?? '',
    businessPhones: (user.businessPhones ?? []).join(', '),
    location: user.location ?? '',
    preferredLanguage: user.preferredLanguage ?? '',
    streetAddress: user.streetAddress ?? '',
    city: user.city ?? '',
    state: user.state ?? '',
    postalCode: user.postalCode ?? '',
    country: user.country ?? '',
  })

  useEffect(() => {
    setForm({
      displayName: user.name,
      givenName: user.givenName ?? '',
      surname: user.surname ?? '',
      jobTitle: user.jobTitle ?? '',
      department: user.department ?? '',
      officeLocation: user.officeLocation ?? '',
      companyName: user.companyName ?? '',
      employeeId: user.employeeId ?? '',
      employeeType: user.employeeType ?? '',
      mobilePhone: user.mobilePhone ?? '',
      businessPhones: (user.businessPhones ?? []).join(', '),
      location: user.location ?? '',
      preferredLanguage: user.preferredLanguage ?? '',
      streetAddress: user.streetAddress ?? '',
      city: user.city ?? '',
      state: user.state ?? '',
      postalCode: user.postalCode ?? '',
      country: user.country ?? '',
    })
  }, [user.id])

  const update = (field: keyof typeof form) => (event: ChangeEvent<HTMLInputElement>) => {
    setForm((current) => ({ ...current, [field]: event.target.value }))
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    setBusy(true)
    try {
      await onSave({
        displayName: form.displayName,
        givenName: form.givenName,
        surname: form.surname,
        jobTitle: form.jobTitle,
        department: form.department,
        officeLocation: form.officeLocation,
        companyName: form.companyName,
        employeeId: form.employeeId,
        employeeType: form.employeeType,
        mobilePhone: form.mobilePhone,
        businessPhones: form.businessPhones.split(',').map((value) => value.trim()).filter(Boolean),
        location: form.location,
        preferredLanguage: form.preferredLanguage,
        streetAddress: form.streetAddress,
        city: form.city,
        state: form.state,
        postalCode: form.postalCode,
        country: form.country,
      })
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="drawer-section" onSubmit={submit}>
      <div className="drawer-subhead">
        <strong>Profile details</strong>
        <span className="muted">Changes are applied through Microsoft Graph</span>
      </div>
      <div className="form-grid">
        <label className="field field-full"><span>Display name</span><input value={form.displayName} onChange={update('displayName')} required disabled={!canWrite || busy} /></label>
        <label className="field"><span>First name</span><input value={form.givenName} onChange={update('givenName')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Last name</span><input value={form.surname} onChange={update('surname')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Job title</span><input value={form.jobTitle} onChange={update('jobTitle')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Department</span><input value={form.department} onChange={update('department')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Office</span><input value={form.officeLocation} onChange={update('officeLocation')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Company</span><input value={form.companyName} onChange={update('companyName')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Employee ID</span><input value={form.employeeId} onChange={update('employeeId')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Employee type</span><input value={form.employeeType} onChange={update('employeeType')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Mobile phone</span><input value={form.mobilePhone} onChange={update('mobilePhone')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Business phones</span><input value={form.businessPhones} onChange={update('businessPhones')} placeholder="Comma separated" disabled={!canWrite || busy} /></label>
        <label className="field"><span>Usage location</span><input value={form.location} onChange={update('location')} maxLength={2} placeholder="US" disabled={!canWrite || busy} /></label>
        <label className="field"><span>Preferred language</span><input value={form.preferredLanguage} onChange={update('preferredLanguage')} placeholder="en-US" disabled={!canWrite || busy} /></label>
        <label className="field field-full"><span>Street address</span><input value={form.streetAddress} onChange={update('streetAddress')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>City</span><input value={form.city} onChange={update('city')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>State</span><input value={form.state} onChange={update('state')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Postal code</span><input value={form.postalCode} onChange={update('postalCode')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>Country</span><input value={form.country} onChange={update('country')} disabled={!canWrite || busy} /></label>
        <label className="field"><span>UPN</span><input value={user.upn} readOnly /></label>
        <label className="field"><span>Mail</span><input value={user.mail ?? ''} readOnly placeholder="Not returned by Graph" /></label>
        <label className="field"><span>User type</span><input value={user.userType ?? ''} readOnly /></label>
      </div>
      <p className="field-help">UPN and mail are read-only here. Usage location must be a two-letter country code. Profile changes are audited.</p>
      <div className="drawer-actions">
        <button className="btn btn-primary btn-sm" type="submit" disabled={!canWrite || busy}>{busy ? 'Saving…' : 'Save profile'}</button>
      </div>
    </form>
  )
}

function UserRoleEditor({
  user,
  busy,
  roleOptions,
  canWrite,
  onChange,
}: {
  user: User
  busy: boolean
  roleOptions: string[]
  canWrite: boolean
  onChange: (role: string) => Promise<boolean>
}) {
  const roleChoices = user.role !== '—' && !user.role.includes(',') && !roleOptions.includes(user.role)
    ? [...roleOptions, user.role]
    : roleOptions
  const known = user.role === '—' || roleChoices.includes(user.role)
  const current = known ? user.role : ''
  const [selected, setSelected] = useState(current)

  useEffect(() => {
    setSelected(known ? user.role : '')
  }, [user.id, user.role, known])

  return (
    <div className="drawer-section">
      <div className="role-card">
        <div><span>Assigned role</span><strong>{user.role === '—' ? 'No administrator role' : user.role}</strong></div>
      </div>
      <label className="field field-full">
        <span>Set administrator role</span>
        <select value={selected} onChange={(event) => setSelected(event.target.value)} disabled={busy}>
          {!known ? <option value="" disabled>Multiple roles assigned</option> : null}
          <option value="—">No administrator role</option>
          {roleChoices.map((role) => <option key={role} value={role}>{role}</option>)}
        </select>
      </label>
      <div className="app-card-actions">
        <button
          className="btn btn-secondary btn-sm"
          disabled={!canWrite || busy || !selected || selected === user.role}
          onClick={() => void onChange(selected)}
        >
          <UserCog size={14} /> {busy ? 'Applying…' : 'Apply role'}
        </button>
        <button
          className="btn btn-danger btn-sm"
          disabled={!canWrite || busy || user.role === '—'}
          onClick={() => void onChange('—')}
        >
          Remove all roles
        </button>
      </div>
      <p className="drawer-hint">Changing a role removes the user's configured administrator roles first, then assigns the selected one. This is recorded in the audit log.</p>
    </div>
  )
}

function UserLicenseEditor({
  user,
  options,
  busy,
  canWrite,
  onChange,
}: {
  user: User
  options: Array<{ id: string; name: string }>
  busy: boolean
  canWrite: boolean
  onChange: (user: User, add: string[], remove: string[]) => Promise<boolean>
}) {
  const assignedIds = user.licenseIds ?? []
  const assigned = user.licenses.map((name, index) => ({
    name,
    code: user.licenseCodes?.[index],
    id: assignedIds[index] ?? options.find((option) => option.name === name)?.id ?? '',
  }))
  const available = options.filter((option) => !assignedIds.includes(option.id) && !assigned.some((item) => item.id === option.id))
  const [selected, setSelected] = useState(available[0]?.id ?? '')

  useEffect(() => {
    if (!available.some((option) => option.id === selected)) setSelected(available[0]?.id ?? '')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [available.map((option) => option.id).join(','), selected])

  return (
    <div className="drawer-section">
      {assigned.length ? assigned.map((item) => (
        <div className="license-row" key={`${item.id}-${item.name}`}>
          <div><strong>{item.name}</strong><span>{item.code ? `${item.code} · ` : ''}Assigned · auto-renew</span></div>
          <button
            className="btn btn-ghost btn-sm"
            disabled={!canWrite || busy || !item.id}
            onClick={() => void onChange(user, [], [item.id])}
          >
            Remove
          </button>
        </div>
      )) : <div className="inline-empty">No licenses assigned.</div>}

      <div className="license-assign-row">
        <select className="select" value={selected} onChange={(event) => setSelected(event.target.value)} disabled={busy || !available.length}>
          {available.length ? available.map((option) => <option key={option.id} value={option.id}>{option.name}</option>) : <option value="">No available SKUs</option>}
        </select>
        <button className="btn btn-secondary btn-sm" disabled={!canWrite || busy || !selected} onClick={() => void onChange(user, [selected], [])}>
          <Mail size={14} /> {busy ? 'Assigning…' : 'Assign license'}
        </button>
      </div>
    </div>
  )
}

function CreateUserModal({
  open,
  tenantId,
  tenantName,
  domain,
  licenseOptions,
  roleOptions,
  onClose,
  onCreate,
}: {
  open: boolean
  tenantId: string
  tenantName: string
  domain: string
  licenseOptions: Array<{ id: string; name: string }>
  roleOptions: string[]
  onClose: () => void
  onCreate: (user: User, password: string) => void | Promise<void>
}) {
  const [name, setName] = useState('')
  const [prefix, setPrefix] = useState('')
  const [password, setPassword] = useState('')
  const [license, setLicense] = useState(licenseOptions[0]?.id ?? 'None')
  const [role, setRole] = useState('—')

  useEffect(() => {
    if (licenseOptions.length && license === 'None') setLicense(licenseOptions[0].id)
  }, [licenseOptions, license])

  const submit = (event: FormEvent) => {
    event.preventDefault()
    if (!name.trim() || !prefix.trim() || password.length < 8) return
    const id = `new-${Date.now()}`
    const selected = licenseOptions.find((option) => option.id === license)
    onCreate({
      id,
      tenantId,
      name: name.trim(),
      upn: `${prefix.trim()}@${domain.replace('.onmicrosoft.com', '.com')}`,
      status: 'Enabled',
      licenses: selected ? [selected.name] : [],
      licenseIds: selected ? [selected.id] : [],
      role,
      location: 'US',
      lastSignIn: 'Never',
      created: new Date().toISOString().slice(0, 10),
      initials: name.trim().split(' ').map((part) => part[0]).slice(0, 2).join('').toUpperCase(),
      color: '#0F6CBD',
    }, password)
    setName('')
    setPrefix('')
    setPassword('')
    setLicense(licenseOptions[0]?.id ?? 'None')
    setRole('—')
  }

  return (
    <Modal
      open={open}
      title={`Create user in ${tenantName}`}
      onClose={onClose}
      footer={
        <>
          <button className="btn btn-secondary btn-sm" onClick={onClose}>Cancel</button>
          <button className="btn btn-primary btn-sm" form="create-user-form" type="submit">Create user</button>
        </>
      }
    >
      <form id="create-user-form" className="form-grid" onSubmit={submit}>
        <label className="field"><span>Display name</span><input value={name} onChange={(event) => setName(event.target.value)} placeholder="Alice Chen" required /></label>
        <label className="field"><span>Mail nickname</span><input value={prefix} onChange={(event) => setPrefix(event.target.value)} placeholder="alice.chen" required /></label>
        <label className="field"><span>Initial password</span><input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="new-password" minLength={8} required /></label>
        <label className="field field-full"><span>Domain</span><input value={domain.replace('.onmicrosoft.com', '.com')} readOnly /></label>
        <label className="field"><span>License</span><select value={license} onChange={(event) => setLicense(event.target.value)}>{licenseOptions.map((option) => <option key={option.id} value={option.id}>{option.name}</option>)}<option value="None">None</option></select></label>
        <label className="field"><span>Initial role</span><select value={role} onChange={(event) => setRole(event.target.value)}><option value="—">No administrator role</option>{roleOptions.map((roleName) => <option key={roleName} value={roleName}>{roleName}</option>)}</select></label>
        <p className="field-help field-full">Use a unique password of at least 8 characters. The user must change it at first sign-in when FORCE_CHANGE_PASSWORD is enabled.</p>
      </form>
    </Modal>
  )
}
