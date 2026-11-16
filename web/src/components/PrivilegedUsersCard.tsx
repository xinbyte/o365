import { useEffect, useState } from 'react'
import { ShieldCheck } from 'lucide-react'
import { apiGet, IS_BACKEND } from '../api/client'
import { users as mockUsers } from '../data/mock'
import type { PrivilegedUser } from '../types'
import { Avatar, Badge, Card, CardHeader } from './ui'

export default function PrivilegedUsersCard({ tenantId }: { tenantId: string }) {
  const [rows, setRows] = useState<PrivilegedUser[]>([])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    if (!IS_BACKEND) {
      setRows(mockUsers
        .filter((user) => user.tenantId === tenantId && user.role !== '—')
        .map((user) => ({
          id: user.id,
          roleName: user.role,
          userPrincipalName: user.upn,
          displayName: user.name,
          accountEnabled: user.status === 'Enabled',
          usageLocation: user.location,
          initials: user.initials,
          color: user.color,
        })))
      setLoading(false)
      return () => { active = false }
    }
    setLoading(true)
    setError('')
    apiGet<{ data: PrivilegedUser[] }>(`/tenants/${tenantId}/privileged-users`)
      .then((result) => { if (active) setRows(result.data) })
      .catch((err) => { if (active) setError(err instanceof Error ? err.message : 'Unable to load privileged users') })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tenantId])

  return (
    <Card>
      <CardHeader
        title="All privileged roles"
        description="Every configured administrator role returned by Microsoft Graph, not only Global Administrator."
        action={<Badge tone="neutral"><ShieldCheck size={12} /> {rows.length} assignments</Badge>}
      />
      <div className="table-wrap">
        <table className="data-table">
          <thead>
            <tr><th>User</th><th>Role</th><th>Status</th><th>Location</th></tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={`${row.id}-${row.roleName}`}>
                <td>
                  <div className="entity-cell">
                    <Avatar initials={row.initials} color={row.color} size="sm" />
                    <div><strong>{row.displayName}</strong><span>{row.userPrincipalName}</span></div>
                  </div>
                </td>
                <td><Badge tone="brand">{row.roleName}</Badge></td>
                <td><Badge tone={row.accountEnabled ? 'success' : 'neutral'} dot>{row.accountEnabled ? 'Enabled' : 'Disabled'}</Badge></td>
                <td>{row.usageLocation || '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {loading ? <div className="inline-empty">Loading privileged users…</div> : null}
      {!loading && error ? <div className="inline-empty">{error}</div> : null}
      {!loading && !error && !rows.length ? <div className="inline-empty">No privileged role assignments returned.</div> : null}
    </Card>
  )
}
