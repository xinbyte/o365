import { useState } from 'react'
import { Plus, Trash2 } from 'lucide-react'
import { UsersGlyph } from './icons'
import type { PlatformUser } from '../types'
import { usePlatformUsers } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { Badge, Card, CardHeader, Modal } from './ui'

const roles: PlatformUser['role'][] = ['ADMIN', 'OPERATOR', 'VIEWER']

export default function PlatformUsersCard() {
  const { can, user } = useAuth()
  const canManage = can('platform.write')
  const { users, loading, error, create, updateUser, deleteUser } = usePlatformUsers(canManage)
  const { push } = useToast()
  const [createOpen, setCreateOpen] = useState(false)
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [role, setRole] = useState<PlatformUser['role']>('VIEWER')
  const [busy, setBusy] = useState(false)
  const [promotion, setPromotion] = useState<{ target: PlatformUser; next: PlatformUser['role'] } | null>(null)
  const [promotionPassword, setPromotionPassword] = useState('')

  if (!canManage) return null

  const submit = async () => {
    if (!username.trim() || !password) return
    setBusy(true)
    try {
      await create({ username: username.trim(), password, role })
      push({ title: 'Platform user created', detail: username.trim() })
      setCreateOpen(false)
      setUsername('')
      setPassword('')
      setRole('VIEWER')
    } catch (err) {
      push({ title: 'Create failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  const applyRole = async (target: PlatformUser, next: PlatformUser['role'], password?: string) => {
    setBusy(true)
    try {
      await updateUser(target.seqNo, { role: next, password })
      push({ title: 'Platform role updated', detail: `${target.username}: ${next}` })
    } catch (err) {
      push({ title: 'Role update failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  const changeRole = async (target: PlatformUser, next: PlatformUser['role']) => {
    if (next === 'ADMIN' && target.role !== 'ADMIN') {
      setPromotionPassword('')
      setPromotion({ target, next })
      return
    }
    await applyRole(target, next)
  }

  const confirmPromotion = async () => {
    if (!promotion || !promotionPassword) return
    const current = promotion
    setPromotion(null)
    await applyRole(current.target, current.next, promotionPassword)
    setPromotionPassword('')
  }

  const toggleEnabled = async (target: PlatformUser) => {
    setBusy(true)
    try {
      await updateUser(target.seqNo, { enabled: !target.enabled })
      push({ title: target.enabled ? 'Platform user disabled' : 'Platform user enabled', detail: target.username })
    } catch (err) {
      push({ title: 'Status update failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  const remove = async (target: PlatformUser) => {
    if (!window.confirm(`Delete platform user ${target.username}?`)) return
    setBusy(true)
    try {
      await deleteUser(target.seqNo)
      push({ title: 'Platform user deleted', detail: target.username, tone: 'danger' })
    } catch (err) {
      push({ title: 'Delete failed', detail: err instanceof Error ? err.message : 'The backend rejected the request.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="span-2">
      <CardHeader
        title="Platform users"
        description="ADMIN can manage settings and secrets; OPERATOR can run tenant operations; VIEWER is read-only."
        action={<button className="btn btn-secondary btn-sm" onClick={() => setCreateOpen(true)} disabled={busy}><Plus size={14} /> Add user</button>}
      />
      {loading ? <div className="inline-empty">Loading platform users…</div> : null}
      {!loading && error ? <div className="inline-empty">{error}</div> : null}
      {!loading && !error ? (
        <div className="table-wrap">
          <table className="data-table">
            <thead><tr><th>User</th><th>Role</th><th>Status</th><th /></tr></thead>
            <tbody>
              {users.map((item) => {
                const isSelf = item.username === user?.username
                return (
                  <tr key={item.seqNo}>
                    <td><div className="entity-cell"><span className="icon-tile"><UsersGlyph size={15} /></span><div><strong>{item.username}</strong><span>{isSelf ? 'This session' : 'Platform account'}</span></div></div></td>
                    <td>
                      <select className="select select-compact" value={item.role} disabled={busy || isSelf} onChange={(event) => void changeRole(item, event.target.value as PlatformUser['role'])}>
                        {roles.map((value) => <option key={value} value={value}>{value}</option>)}
                      </select>
                    </td>
                    <td><Badge tone={item.enabled ? 'success' : 'neutral'} dot>{item.enabled ? 'Enabled' : 'Disabled'}</Badge></td>
                    <td>
                      <div className="row-actions">
                        <button className="btn btn-ghost btn-xs" disabled={busy || isSelf} onClick={() => void toggleEnabled(item)}>{item.enabled ? 'Disable' : 'Enable'}</button>
                        <button className="btn btn-ghost btn-xs text-danger" disabled={busy || isSelf} onClick={() => void remove(item)}><Trash2 size={13} /> Delete</button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      ) : null}

      <Modal
        open={createOpen}
        title="Add platform user"
        onClose={() => { setCreateOpen(false); setUsername(''); setPassword(''); setRole('VIEWER') }}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => { setCreateOpen(false); setUsername(''); setPassword(''); setRole('VIEWER') }} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={submit} disabled={busy || !username.trim() || !password}>{busy ? 'Creating…' : 'Create user'}</button>
          </>
        }
      >
        <label className="field field-full"><span>Username</span><input value={username} onChange={(event) => setUsername(event.target.value)} autoFocus /></label>
        <label className="field field-full"><span>Password</span><input type="password" autoComplete="new-password" value={password} onChange={(event) => setPassword(event.target.value)} /></label>
        <label className="field field-full"><span>Role</span><select value={role} onChange={(event) => setRole(event.target.value as PlatformUser['role'])}>{roles.map((value) => <option key={value} value={value}>{value}</option>)}</select></label>
      </Modal>

      <Modal
        open={Boolean(promotion)}
        title="Set administrator password"
        onClose={() => { setPromotion(null); setPromotionPassword('') }}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => { setPromotion(null); setPromotionPassword('') }} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={() => void confirmPromotion()} disabled={busy || !promotionPassword}>{busy ? 'Promoting…' : 'Promote to ADMIN'}</button>
          </>
        }
      >
        <p className="modal-copy">Promoting {promotion?.target.username} requires a new password so the administrator encryption key can be wrapped for this account.</p>
        <label className="field field-full"><span>New administrator password</span><input type="password" autoComplete="new-password" value={promotionPassword} onChange={(event) => setPromotionPassword(event.target.value)} autoFocus /></label>
      </Modal>
    </Card>
  )
}
