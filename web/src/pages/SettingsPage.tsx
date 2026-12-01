import { useMemo, useState } from 'react'
import { Bell, Cloud, KeyRound, Monitor, Moon, Palette, RotateCcw, ShieldCheck, SlidersHorizontal, Sun, TriangleAlert, Webhook } from 'lucide-react'
import { useTheme, type SurfaceStyle, type ThemeMode } from '../lib/theme'
import { useLanguage, type Lang } from '../lib/i18n'
import { useSettings } from '../lib/data'
import { useAuth } from '../lib/auth'
import { apiPost, requestStepUp } from '../api/client'
import { useToast } from '../lib/toast'
import { Badge, Card, CardHeader, Modal, PageHeader } from '../components/ui'
import PlatformUsersCard from '../components/PlatformUsersCard'

const themes: Array<{ id: ThemeMode; label: string; description: string; icon: typeof Sun }> = [
  { id: 'light', label: 'Light', description: 'Fluent light surfaces', icon: Sun },
  { id: 'dark', label: 'Dark', description: 'Low-glare operations theme', icon: Moon },
  { id: 'system', label: 'System', description: 'Follow OS preference', icon: Monitor },
]

export default function SettingsPage() {
  const { mode, setMode, surface, setSurface } = useTheme()
  const { lang, setLang } = useLanguage()
  const { settings, loading, error: settingsError, save, reset } = useSettings()
  const { role, can } = useAuth()
  const { push } = useToast()
  const [editorOpen, setEditorOpen] = useState(false)
  const [draft, setDraft] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [resetOpen, setResetOpen] = useState(false)
  const [passwordOpen, setPasswordOpen] = useState(false)
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [passwordError, setPasswordError] = useState('')

  const items = settings?.items ?? []
  const byKey = useMemo(() => new Map(items.map((item) => [item.key, item])), [items])
  const integrations = settings?.integrations

  const openEditor = () => {
    setDraft(Object.fromEntries(items.map((item) => [item.key, item.value])))
    setEditorOpen(true)
  }

  const saveSettings = async () => {
    setBusy(true)
    try {
      await save(items.map((item) => ({ ...item, value: draft[item.key] ?? item.value })))
      push({ title: 'Settings saved', detail: 'ta_master_cd was updated.' })
      setEditorOpen(false); setDraft({})
    } catch (err) {
      push({ title: 'Settings save failed', detail: err instanceof Error ? err.message : 'The backend rejected the update.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  const changePassword = async () => {
    setPasswordError('')
    if (!currentPassword || !newPassword) {
      setPasswordError('Current and new passwords are required.')
      return
    }
    if (newPassword !== confirmPassword) {
      setPasswordError('New passwords do not match.')
      return
    }
    setBusy(true)
    try {
      await apiPost('/auth/password', { currentPassword, newPassword })
      setPasswordOpen(false)
      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
      push({ title: 'Password changed', detail: 'The encryption key was re-wrapped with the new password.' })
    } catch (err) {
      setPasswordError(err instanceof Error ? err.message : 'Unable to change the password.')
    } finally {
      setBusy(false)
    }
  }

  const resetSettings = async () => {
    setBusy(true)
    try {
      const ok = await reset()
      push({ title: ok ? 'Configuration reset' : 'Reset failed', detail: okayDetail(ok), tone: ok ? 'success' : 'danger' })
      setResetOpen(false)
    } catch (err) {
      push({ title: 'Reset failed', detail: err instanceof Error ? err.message : 'The backend rejected the reset.', tone: 'danger' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <PageHeader
        eyebrow="Settings"
        title="System settings"
        description="Appearance, integrations, security, and platform configuration."
        actions={<button className="btn btn-secondary btn-sm" onClick={openEditor} disabled={!can('settings.write') || !items.length} title={can('settings.write') ? undefined : 'Administrator role required'}><SlidersHorizontal size={15} /> Open configuration editor</button>}
      />

      {settingsError ? <div className="inline-empty">{settingsError}</div> : null}
      <div className="settings-grid">
        <Card>
          <CardHeader title="Appearance" description="Theme and density preferences" action={<Palette size={16} />} />
          <div className="theme-options">
            {themes.map((theme) => {
              const Icon = theme.icon
              return (
                <button key={theme.id} className={`theme-option ${mode === theme.id ? 'theme-option-active' : ''}`} onClick={() => setMode(theme.id)}>
                  <span className="theme-swatch"><Icon size={18} /></span>
                  <strong>{theme.label}</strong>
                  <span>{theme.description}</span>
                </button>
              )
            })}
          </div>
          <div className="setting-row">
            <div><strong>Surface style</strong><span>Standard or Fluent Mica frosted surface</span></div>
            <select className="select select-compact" value={surface} onChange={(event) => setSurface(event.target.value as SurfaceStyle)}>
              <option value="classic">Classic</option>
              <option value="mica">Mica</option>
            </select>
          </div>
          <div className="setting-row"><div><strong>Language</strong><span>UI language and report labels</span></div><select className="select select-compact" value={lang} onChange={(event) => setLang(event.target.value as Lang)}><option value="zh">简体中文</option><option value="en">English</option></select></div>
        </Card>

        <Card>
          <CardHeader title="System configuration" description="Live values from ta_master_cd" action={<SlidersHorizontal size={16} />} />
          {loading ? <div className="inline-empty">Loading configuration…</div> : (
            <div className="settings-list">
              {['GLOBAL_REG', 'GEN_APP_RPT', 'GEN_APP_RPT_CRON', 'WX_CALLBACK_IND', 'CF_AUTH_EMAIL', 'DEFAULT_ADMIN_ROLE_ID'].map((key) => {
                const item = byKey.get(key)
                return (
                  <div className="setting-row" key={key}>
                    <div><strong>{key}</strong><span>{item?.decode || key}</span></div>
                    {item?.sensitive ? <span className="mono muted">{item.value || 'Not configured'}</span> : <span className={item?.value ? 'mono' : 'muted'}>{item?.value || 'Not configured'}</span>}
                  </div>
                )
              })}
            </div>
          )}
          <button className="card-link" onClick={openEditor} disabled={!items.length}>Open full configuration editor</button>
        </Card>

        <Card>
          <CardHeader title="Integrations" description="External services used by automation" action={<Webhook size={16} />} />
          <div className="integration-list">
            <div className="integration-item"><span className="integration-icon"><Cloud size={16} /></span><div><strong>Cloudflare</strong><span>Automatic DNS verification</span></div><Badge tone={integrations?.cloudflareConfigured ? 'success' : 'neutral'}>{integrations?.cloudflareConfigured ? 'Configured' : 'Not configured'}</Badge></div>
            <div className="integration-item"><span className="integration-icon"><Bell size={16} /></span><div><strong>WeChat Work</strong><span>Login approval and alerts</span></div><Badge tone={integrations?.wechatEnabled ? 'success' : 'neutral'}>{integrations?.wechatEnabled ? 'Enabled' : 'Disabled'}</Badge></div>
            <div className="integration-item"><span className="integration-icon"><KeyRound size={16} /></span><div><strong>Microsoft Graph</strong><span>Tenant automation</span></div><Badge tone={(integrations?.graphTenants ?? 0) > 0 ? 'success' : 'warning'}>{integrations?.graphTenants ?? 0} tenant(s)</Badge></div>
          </div>
        </Card>

        <Card>
          <CardHeader title="Security & access" description="Platform roles and session policy" action={<ShieldCheck size={16} />} />
          <div className="settings-list">
            <div className="setting-row"><div><strong>Your platform role</strong><span>ADMIN can manage settings and secrets; OPERATOR can run tenant writes; VIEWER is read-only</span></div><Badge tone={role === 'ADMIN' ? 'success' : role === 'OPERATOR' ? 'info' : 'neutral'}>{role}</Badge></div>
            <div className="setting-row"><div><strong>Step-up authentication</strong><span>Required for secrets, tenant deletion, domain deletion, settings reset, and platform role changes</span></div><button className="btn btn-secondary btn-sm" onClick={requestStepUp}>Verify password</button></div>
            <div className="setting-row"><div><strong>Administrator password</strong><span>Change the password that unwraps the encryption key</span></div><button className="btn btn-secondary btn-sm" onClick={() => setPasswordOpen(true)}>Change password</button></div>
            <div className="setting-row"><div><strong>Session idle timeout</strong><span>Sign out inactive sessions</span></div><span>Server default</span></div>
            <div className="setting-row"><div><strong>Audit retention</strong><span>Automatic purge after 90 days</span></div><span>Database</span></div>
          </div>
        </Card>

        <PlatformUsersCard />

        <Card className="span-2 danger-zone">
          <CardHeader title="Danger zone" description="Destructive actions require explicit confirmation" action={<TriangleAlert size={16} />} />
          <div className="danger-zone-row">
            <div><strong>Reset system configuration</strong><p>Reloads ta_master_cd from the seed SQL. Preserves GLOBAL_REG. This cannot be undone.</p></div>
            <button className="btn btn-danger btn-sm" onClick={() => setResetOpen(true)} disabled={!can('settings.write') || busy} title={can('settings.write') ? undefined : 'Administrator role required'}>Reset configuration</button>
          </div>
          <div className="danger-zone-row">
            <div><strong>Delete tenant</strong><p>Tenant deletion is available from Tenants → Edit → Delete, with cached data cleanup.</p></div>
            <button className="btn btn-danger btn-sm" disabled title="Use Tenants → Edit → Delete.">Delete tenant</button>
          </div>
          <div className="danger-zone-row">
            <div><strong>Reset preferences</strong><p>Theme, surface, and language are stored locally in this browser.</p></div>
            <button className="btn btn-secondary btn-sm" onClick={() => { setMode('system'); setSurface('classic'); setLang('zh') }}><RotateCcw size={14} /> Reset preferences</button>
          </div>
        </Card>
      </div>

      <Modal
        open={editorOpen}
        title="System configuration editor"
        onClose={() => { setEditorOpen(false); setDraft({}) }}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => { setEditorOpen(false); setDraft({}) }} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={saveSettings} disabled={!can('settings.write') || busy}>{busy ? 'Saving…' : 'Save configuration'}</button>
          </>
        }
      >
        <p className="modal-copy">Sensitive values are masked. Leave a masked value unchanged to keep the existing secret; enter a new value to replace it.</p>
        <div className="config-editor">
          {items.map((item) => (
            <label className="field" key={item.key}>
              <span>{item.key}{item.sensitive ? ' · sensitive' : ''}</span>
              <input
                type={item.sensitive ? 'password' : 'text'}
                autoComplete={item.sensitive ? 'new-password' : undefined}
                value={draft[item.key] ?? item.value}
                onChange={(event) => setDraft((current) => ({ ...current, [item.key]: event.target.value }))}
                placeholder={item.sensitive ? 'Leave masked to keep current value' : ''}
              />
            </label>
          ))}
        </div>
      </Modal>

      <Modal
        open={passwordOpen}
        title="Change administrator password"
        onClose={() => { if (!busy) { setPasswordOpen(false); setCurrentPassword(''); setNewPassword(''); setConfirmPassword(''); setPasswordError('') } }}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => { setPasswordOpen(false); setCurrentPassword(''); setNewPassword(''); setConfirmPassword(''); setPasswordError('') }} disabled={busy}>Cancel</button>
            <button className="btn btn-primary btn-sm" onClick={changePassword} disabled={busy || !currentPassword || !newPassword || !confirmPassword}>{busy ? 'Changing…' : 'Change password'}</button>
          </>
        }
      >
        <p className="modal-copy">The encryption key is re-wrapped with the new password. Use this before exposing the panel outside a trusted network.</p>
        <label className="field field-full"><span>Current password</span><input type="password" autoComplete="current-password" value={currentPassword} onChange={(event) => setCurrentPassword(event.target.value)} /></label>
        <label className="field field-full"><span>New password</span><input type="password" autoComplete="new-password" value={newPassword} onChange={(event) => setNewPassword(event.target.value)} /></label>
        <label className="field field-full"><span>Confirm new password</span><input type="password" autoComplete="new-password" value={confirmPassword} onChange={(event) => setConfirmPassword(event.target.value)} /></label>
        {passwordError ? <div className="form-error">{passwordError}</div> : null}
      </Modal>

      <Modal
        open={resetOpen}
        title="Reset system configuration?"
        onClose={() => setResetOpen(false)}
        footer={
          <>
            <button className="btn btn-secondary btn-sm" onClick={() => setResetOpen(false)} disabled={busy}>Cancel</button>
            <button className="btn btn-danger btn-sm" onClick={resetSettings} disabled={!can('settings.write') || busy}>{busy ? 'Resetting…' : 'Reset configuration'}</button>
          </>
        }
      >
        <p className="modal-copy">This reloads ta_master_cd from the seed SQL and preserves GLOBAL_REG. Other custom configuration will be lost.</p>
      </Modal>
    </>
  )
}

function okayDetail(ok: boolean) {
  return ok ? 'ta_master_cd was reloaded.' : 'The backend did not confirm the reset.'
}
