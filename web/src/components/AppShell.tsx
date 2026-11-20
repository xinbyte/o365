import { useEffect, useMemo, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import {
  Activity,
  Bell,
  Building2,
  ChevronDown,
  ChevronsUpDown,
  Command,
  FileText,
  Languages,
  LogOut,
  Menu,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  Search,
  ShieldCheck,
  Sun,
  X,
} from 'lucide-react'
import {
  AlertGlyph,
  ApplicationGlyph,
  AuditGlyph,
  BrandGlyph,
  DomainGlyph,
  InvitationGlyph,
  LicenseGlyph,
  PortfolioGlyph,
  ReportGlyph,
  SettingsGlyph,
  ShieldGlyph,
  TenantGlyph,
  UsersGlyph,
} from './icons'
import { useTheme } from '../lib/theme'
import { useTenant } from '../lib/tenant'
import { useLanguage } from '../lib/i18n'
import { useData, useJobs, useNotifications } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { classNames } from '../lib/format'
import { Avatar, Badge, HealthRing } from './ui'

const navGroups = [
  {
    label: 'Overview',
    items: [{ label: 'Portfolio', icon: PortfolioGlyph, path: '/' }],
  },
  {
    label: 'Manage',
    items: [
      { label: 'Tenants', icon: TenantGlyph, path: '/tenants' },
      { label: 'Users', icon: UsersGlyph, path: '/t/:tenantId/users' },
      { label: 'Administrators', icon: ShieldGlyph, path: '/t/:tenantId/users?role=Global%20Administrator' },
      { label: 'Invitations', icon: InvitationGlyph, path: '/t/:tenantId/invitations' },
    ],
  },
  {
    label: 'Resources',
    items: [
      { label: 'Licensing', icon: LicenseGlyph, path: '/t/:tenantId/licenses' },
      { label: 'Domains', icon: DomainGlyph, path: '/t/:tenantId/domains' },
      { label: 'Applications', icon: ApplicationGlyph, path: '/t/:tenantId/apps' },
    ],
  },
  {
    label: 'Insights',
    items: [
      { label: 'Alerts', icon: AlertGlyph, path: '/alerts' },
      { label: 'Reports', icon: ReportGlyph, path: '/reports' },
      { label: 'Operations', icon: AuditGlyph, path: '/operations' },
    ],
  },
  {
    label: 'Settings',
    items: [{ label: 'Settings', icon: SettingsGlyph, path: '/settings' }],
  },
]

function TenantSwitcher() {
  const { tenants, current, activateTenant } = useTenant()
  const { push } = useToast()
  const [open, setOpen] = useState(false)
  const [query, setQuery] = useState('')
  const navigate = useNavigate()
  const location = useLocation()

  const filtered = tenants.filter((tenant) =>
    `${tenant.name} ${tenant.domain}`.toLowerCase().includes(query.toLowerCase()),
  )

  return (
    <div className="tenant-switcher">
      <button className="tenant-trigger" onClick={() => setOpen((v) => !v)} aria-expanded={open}>
        <Avatar initials={current.initials} color={current.color} size="sm" />
        <span className="tenant-trigger-copy">
          <strong>{current.name}</strong>
          <small>{current.domain}</small>
        </span>
        <span className={classNames('status-dot', current.healthTone)} />
        <ChevronsUpDown size={14} />
      </button>
      {open ? (
        <div className="tenant-popover" onMouseLeave={() => setOpen(false)}>
          <div className="popover-search">
            <Search size={14} />
            <input autoFocus value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search tenants..." />
          </div>
          <div className="tenant-options">
            {filtered.map((tenant) => (
              <button
                key={tenant.id}
                className={classNames('tenant-option', tenant.id === current.id && 'tenant-option-active')}
                onClick={async () => {
                  try {
                    await activateTenant(tenant.id)
                    setOpen(false)
                    const match = location.pathname.match(/^\/(?:t|tenants)\/([^/]+)(\/.*)?$/)
                    if (!match) return
                    const params = new URLSearchParams(location.search)
                    params.delete('page')
                    const search = params.toString()
                    const next = `${location.pathname.startsWith('/tenants/') ? '/tenants/' : '/t/'}${tenant.id}${match[2] ?? ''}`
                    navigate(`${next}${search ? `?${search}` : ''}${location.hash}`)
                  } catch (err) {
                    push({ title: 'Tenant switch failed', detail: err instanceof Error ? err.message : 'The backend rejected the activation.', tone: 'danger' })
                  }
                }}
              >
                <Avatar initials={tenant.initials} color={tenant.color} size="sm" />
                <span>
                  <strong>{tenant.name}</strong>
                  <small>{tenant.domain}</small>
                </span>
                <HealthRing score={tenant.health} size={32} />
              </button>
            ))}
          </div>
          <button
            className="tenant-all"
            onClick={() => {
              setOpen(false)
              navigate('/tenants')
            }}
          >
            <Building2 size={15} /> Manage all tenants
          </button>
        </div>
      ) : null}
    </div>
  )
}

function CommandPalette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const [query, setQuery] = useState('')
  const { tenants, current } = useTenant()
  const navigate = useNavigate()

  const pages = [
    { label: 'Portfolio overview', hint: 'Dashboard', path: '/' },
    { label: 'All tenants', hint: 'Tenants', path: '/tenants' },
    { label: 'Users', hint: 'Identity', path: `/t/${current.id}/users` },
    { label: 'Licensing', hint: 'Resources', path: `/t/${current.id}/licenses` },
    { label: 'Reports', hint: 'Insights', path: '/reports' },
    { label: 'Operations', hint: 'Jobs and audit', path: '/operations' },
    { label: 'Settings', hint: 'System', path: '/settings' },
  ]
  const results = useMemo(() => {
    const q = query.toLowerCase()
    return [
      ...pages.filter((page) => `${page.label} ${page.hint}`.toLowerCase().includes(q)).map((page) => ({ ...page, kind: 'Page' })),
      ...tenants.filter((tenant) => `${tenant.name} ${tenant.domain}`.toLowerCase().includes(q)).map((tenant) => ({
        label: tenant.name,
        hint: tenant.domain,
        path: `/tenants/${tenant.id}`,
        kind: 'Tenant',
      })),
    ].slice(0, 10)
  }, [query, tenants])

  useEffect(() => {
    if (!open) setQuery('')
  }, [open])

  if (!open) return null
  return (
    <div className="command-overlay" onMouseDown={(event) => event.target === event.currentTarget && onClose()}>
      <div className="command" role="dialog" aria-modal="true" aria-label="Command palette">
        <div className="command-input">
          <Search size={18} />
          <input autoFocus value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search pages and tenants..." />
          <kbd>Esc</kbd>
        </div>
        <div className="command-results">
          {results.map((item) => (
            <button
              key={`${item.kind}-${item.path}`}
              className="command-item"
              onClick={() => {
                navigate(item.path)
                onClose()
              }}
            >
              <span className="command-kind">{item.kind}</span>
              <span>
                <strong>{item.label}</strong>
                <small>{item.hint}</small>
              </span>
            </button>
          ))}
          {!results.length ? <div className="command-empty">No results for “{query}”</div> : null}
        </div>
        <div className="command-footer">
          <span><Command size={12} /> K</span> to open <span>↑↓</span> to navigate <span>↵</span> to select
        </div>
      </div>
    </div>
  )
}

export default function AppShell() {
  const { current } = useTenant()
  const { resolved, toggle } = useTheme()
  const { lang, toggle: toggleLang } = useLanguage()
  const { source } = useData()
  const { items: notifications, unread, refresh: refreshNotifications, markRead, markAll } = useNotifications()
  const { jobs } = useJobs()
  const runningJobs = jobs.filter((job) => job.status === 'RUNNING' || job.status === 'QUEUED').length
  const { user, logout, role, canWrite } = useAuth()
  const { push } = useToast()
  const location = useLocation()
  const navigate = useNavigate()
  const [collapsed, setCollapsed] = useState(false)
  const [mobileOpen, setMobileOpen] = useState(false)
  const [commandOpen, setCommandOpen] = useState(false)
  const [notificationsOpen, setNotificationsOpen] = useState(false)

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setCommandOpen((value) => !value)
      }
      if (event.key === 'Escape') {
        setCommandOpen(false)
        setNotificationsOpen(false)
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  useEffect(() => {
    setMobileOpen(false)
  }, [location.pathname])

  const resolvePath = (path: string) => path.replace(':tenantId', current.id)
  const isActive = (path: string) => {
    const resolved = resolvePath(path)
    const [base, query] = resolved.split('?')
    if (query) {
      const expected = new URLSearchParams(query)
      const actual = new URLSearchParams(location.search)
      return location.pathname === base && expected.get('role') === actual.get('role')
    }
    if (base.endsWith('/users') && new URLSearchParams(location.search).get('role')) return false
    if (base === '/') return location.pathname === '/'
    return location.pathname === base || location.pathname.startsWith(`${base}/`)
  }
  return (
    <div className={classNames('app', collapsed && 'app-collapsed')}>
      <aside className={classNames('sidebar', mobileOpen && 'sidebar-mobile-open')}>
        <div className="sidebar-brand">
          <div className="brand-mark"><BrandGlyph size={20} /></div>
          <div className="brand-copy">
            <strong>O365 Admin</strong>
            <span>Tenant operations</span>
          </div>
          <button className="icon-btn sidebar-collapse" onClick={() => setCollapsed((value) => !value)} aria-label="Collapse sidebar">
            {collapsed ? <PanelLeftOpen size={17} /> : <PanelLeftClose size={17} />}
          </button>
          <button className="icon-btn sidebar-close" onClick={() => setMobileOpen(false)} aria-label="Close menu">
            <X size={17} />
          </button>
        </div>

        <nav className="sidebar-nav">
          {navGroups.map((group) => (
            <div className="nav-group" key={group.label}>
              <div className="nav-label">{group.label}</div>
              {group.items.map((item) => {
                const Icon = item.icon
                return (
                  <NavLink
                    key={item.label}
                    to={resolvePath(item.path)}
                    className={classNames('nav-item', isActive(item.path) && 'nav-item-active')}
                    title={collapsed ? item.label : undefined}
                  >
                    <Icon size={17} />
                    <span>{item.label}</span>
                    {item.label === 'Operations' && runningJobs ? <span className="nav-badge">{runningJobs}</span> : null}
                  </NavLink>
                )
              })}
            </div>
          ))}
        </nav>

        <div className="sidebar-footer">
          <div className="env-row">
            <span className="env-dot" /> Production
            <span className={`env-source ${source === 'backend' && user?.mode !== 'demo' ? 'env-live' : 'env-mock'}`}>{source === 'mock' ? 'MOCK' : user?.mode === 'demo' ? 'DEMO' : 'API'}</span>
            <span className="env-version">v2.0.0</span>
          </div>
          <div className="sidebar-user">
            <Avatar initials={(user?.username ?? 'MC').slice(0, 2).toUpperCase()} color="#5C2D91" size="sm" />
            <span>
              <strong>{user?.username ?? 'Mia Chen'}</strong>
              <small>{source === 'backend' ? `${user?.mode === 'demo' ? 'Demo' : 'Backend'} · ${role}` : 'Mock session'}</small>
            </span>
            {source === 'backend' ? (
              <button
                className="icon-btn icon-btn-sm"
                onClick={() => {
                  void logout().catch((err) => push({
                    title: 'Sign out failed',
                    detail: err instanceof Error ? err.message : 'The server did not confirm sign out.',
                    tone: 'danger',
                  }))
                }}
                title="Sign out"
                aria-label="Sign out"
              >
                <LogOut size={14} />
              </button>
            ) : <ChevronDown size={14} />}
          </div>
        </div>
      </aside>

      {mobileOpen ? <div className="sidebar-scrim" onClick={() => setMobileOpen(false)} /> : null}

      <div className="main">
        <header className="topbar">
          <div className="topbar-left">
            <button className="icon-btn mobile-menu" onClick={() => setMobileOpen(true)} aria-label="Open menu">
              <Menu size={19} />
            </button>
            <button className="search-trigger" onClick={() => setCommandOpen(true)}>
              <Search size={16} />
              <span>Search everything</span>
              <kbd>⌘K</kbd>
            </button>
            <TenantSwitcher />
          </div>
          <div className="topbar-right">
            <div className="notification-wrap">
              <button className="icon-btn" onClick={() => { setNotificationsOpen((value) => !value); void refreshNotifications() }} aria-label="Notifications">
                <Bell size={18} />
                {unread ? <span className="notification-dot">{unread}</span> : null}
              </button>
              {notificationsOpen ? (
                <div className="notification-popover">
                  <div className="notification-head">
                    <strong>Notifications</strong>
                    <Badge tone={unread ? 'danger' : 'neutral'}>{unread ? `${unread} open` : 'All read'}</Badge>
                  </div>
                  {notifications.slice(0, 4).map((item) => (
                    <button
                      className={classNames('notification-item', item.read && 'notification-item-read')}
                      key={item.id}
                      onClick={() => {
                        void markRead([item.id])
                        navigate(item.href)
                        setNotificationsOpen(false)
                      }}
                    >
                      <span className={classNames('alert-dot', item.severity)} />
                      <div>
                        <strong>{item.title}</strong>
                        <small>{item.tenant} · {item.time}</small>
                      </div>
                    </button>
                  ))}
                  {!notifications.length ? <div className="inline-empty">No active notifications.</div> : null}
                  <button className="notification-all" onClick={() => void markAll()} disabled={!unread}>Mark all read</button>
                </div>
              ) : null}
            </div>
            <button className="icon-btn lang-toggle" onClick={toggleLang} aria-label="Switch language" title="Switch language">
              <Languages size={16} />
              <span>{lang === 'zh' ? 'EN' : '中'}</span>
            </button>
            <button className="icon-btn" onClick={toggle} aria-label="Toggle theme" title="Toggle theme">
              {resolved === 'dark' ? <Sun size={18} /> : <Moon size={18} />}
            </button>
          </div>
        </header>

        <main className="content">
          {!canWrite ? <div className="banner banner-warning"><ShieldCheck size={17} /><div><strong>Read-only platform role</strong><p>VIEWER can read data but the server rejects write operations.</p></div></div> : null}
          <Outlet />
        </main>
      </div>

      <CommandPalette open={commandOpen} onClose={() => setCommandOpen(false)} />
    </div>
  )
}

export function PageTabs() {
  return (
    <div className="page-tabs">
      <span><Activity size={14} /> Live</span>
      <span><FileText size={14} /> Reports</span>
    </div>
  )
}
