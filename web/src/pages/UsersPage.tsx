import { useEffect, useState } from 'react'
import { useParams, useSearchParams } from 'react-router-dom'
import {
  ChevronLeft,
  ChevronRight,
  Columns3,
  Download,
  MoreHorizontal,
  Plus,
  Search,
  ShieldCheck,
  Trash2,
  UserX,
  X,
} from 'lucide-react'
import { UsersGlyph } from '../components/icons'
import type { User, UserStatus } from '../types'
import { apiPatch, apiPost, IS_BACKEND } from '../api/client'
import { useTenant } from '../lib/tenant'
import { exportCsv } from '../lib/safe'
import { useSettings, useTenantLicenses, useTenantUsers } from '../lib/data'
import PrivilegedUsersCard from '../components/PrivilegedUsersCard'
import { KeyRoundIcon, UserDrawer, type DrawerTab } from '../components/UserDrawer'
import { CreateUserModal } from '../components/CreateUserModal'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import {
  Avatar,
  Badge,
  Card,
  EmptyState,
  LicenseChip,
  Modal,
  PageHeader,
} from '../components/ui'
import { classNames } from '../lib/format'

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
  const { tenants, current, setCurrentId } = useTenant()
  const { canWrite, isAdmin } = useAuth()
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

  const clearFilters = () => {
    setSearchParams(new URLSearchParams(), { replace: true })
    setSelected(new Set())
  }

  const exportUsers = () => {
    exportCsv(
      'o365-users.csv',
      ['name', 'upn', 'status', 'licenses', 'role', 'location', 'lastSignIn'],
      pageRows.map((item) => [item.name, item.upn, item.status, item.licenses.join('; '), item.role, item.location, item.lastSignIn]),
    )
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
            <button className="btn btn-secondary btn-sm" onClick={exportUsers} disabled={!pageRows.length}><Download size={15} /> Export</button>
            <button className="btn btn-primary btn-sm" onClick={() => setCreateOpen(true)} disabled={!isAdmin} title={isAdmin ? undefined : 'Administrator role required'}><Plus size={15} /> Create user</button>
          </>
        }
      />

      {tenantLicenses.error ? <div className="inline-empty">{tenantLicenses.error}</div> : null}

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
            icon={<UsersGlyph size={22} />}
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
              {(() => {
                const count = Math.min(5, pageCount)
                const start = Math.max(1, Math.min(currentPage - 2, pageCount - count + 1))
                return Array.from({ length: count }, (_, index) => {
                  const pageNumber = start + index
                  return <button key={pageNumber} className={classNames('page-btn', currentPage === pageNumber && 'page-btn-active')} onClick={() => goToPage(pageNumber)}>{pageNumber}</button>
                })
              })()}
              <button className="icon-btn icon-btn-sm" disabled={currentPage === pageCount} onClick={() => goToPage(currentPage + 1)} aria-label="Next page"><ChevronRight size={16} /></button>
            </div>
          </div>
        </div>
      </Card>

      {administratorView ? <PrivilegedUsersCard tenantId={tenant.id} /> : null}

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
        canManageRoles={isAdmin}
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

