import { useEffect, useMemo, useRef, useState } from 'react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import {
  Activity,
  Bell,
  Building2,
  ChevronDown,
  ChevronsUpDown,
  Command,
  Layers,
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
import { isSafeInternalHref, safeStorageGet, safeStorageSet } from '../lib/safe'
import { useLanguage } from '../lib/i18n'
import { useData, useJobs, useNotifications } from '../lib/data'
import { useAuth } from '../lib/auth'
import { useToast } from '../lib/toast'
import { classNames } from '../lib/format'
import { filterCommandEntries, resolveRouteBreadcrumb, type CommandEntry } from '../lib/navigation'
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
  const containerRef = useRef<HTMLDivElement>(null)
  const navigate = useNavigate()
  const location = useLocation()

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase()
    if (!q) return tenants
    return tenants.filter((tenant) => `${tenant.name} ${tenant.domain}`.toLowerCase().includes(q))
  }, [tenants, query])

  useEffect(() => {
    if (!open) {
      setQuery('')
      return
    }
    const onPointerDown = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false)
    }
    window.addEventListener('mousedown', onPointerDown)
    window.addEventListener('keydown', onKeyDown)
    return () => {
      window.removeEventListener('mousedown', onPointerDown)
      window.removeEventListener('keydown', onKeyDown)
    }
  }, [open])

  const selectTenant = async (tenantId: string) => {
    try {
      await activateTenant(tenantId)
      setOpen(false)
      const match = location.pathname.match(/^\/(?:t|tenants)\/([^/]+)(\/.*)?$/)
      if (!match) return
      const params = new URLSearchParams(location.search)
      params.delete('page')
      const search = params.toString()
      const next = `${location.pathname.startsWith('/tenants/') ? '/tenants/' : '/t/'}${tenantId}${match[2] ?? ''}`
      navigate(`${next}${search ? `?${search}` : ''}${location.hash}`)
    } catch (err) {
      push({ title: 'Tenant switch failed', detail: err instanceof Error ? err.message : 'The backend rejected the activation.', tone: 'danger' })
    }
  }

  return (
    <div className="tenant-switcher" ref={containerRef}>
      <button className="tenant-trigger" onClick={() => setOpen((v) => !v)} aria-expanded={open} aria-haspopup="dialog">
        <Avatar initials={current.initials} color={current.color} size="sm" />
        <span className="tenant-trigger-copy">
          <strong>{current.name}</strong>
          <small>{current.domain}</small>
        </span>
        <span className={classNames('status-dot', current.healthTone)} />
        <ChevronsUpDown size={14} />
      </button>
      {open ? (
        <div className="tenant-popover" role="dialog" aria-label="Switch tenant">
          <div className="popover-search">
            <Search size={14} />
            <input
              autoFocus
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && filtered.length > 0) {
                  event.preventDefault()
                  void selectTenant(filtered[0].id)
                }
              }}
              placeholder="Search tenants..."
            />
          </div>
          <div className="tenant-popover-meta">
            <span>Tenants</span>
            <span className="mono">{filtered.length}/{tenants.length}</span>
          </div>
          <div className="tenant-options" role="listbox" aria-label="Tenants">
            {filtered.map((tenant) => (
              <button
                key={tenant.id}
                role="option"
                aria-selected={tenant.id === current.id}
                className={classNames('tenant-option', tenant.id === current.id && 'tenant-option-active')}
                onClick={() => void selectTenant(tenant.id)}
              >
                <Avatar initials={tenant.initials} color={tenant.color} size="sm" />
                <span>
                  <strong>{tenant.name}</strong>
                  <small>{tenant.domain}</small>
                </span>
                <HealthRing score={tenant.health} size={32} />
              </button>
            ))}
            {!filtered.length ? <div className="inline-empty">No matching tenants.</div> : null}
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

function CommandPalette({
  open,
  onClose,
  onToggleTheme,
  onToggleSurface,
  onToggleLang,
  onToggleSidebar,
}: {
  open: boolean
  onClose: () => void
  onToggleTheme: () => void
  onToggleSurface: () => void
  onToggleLang: () => void
  onToggleSidebar: () => void
}) {
  const [query, setQuery] = useState('')
  const [activeIndex, setActiveIndex] = useState(0)
  const { tenants, current } = useTenant()
  const dialogRef = useRef<HTMLDivElement>(null)
  const navigate = useNavigate()

  const entries = useMemo<CommandEntry[]>(() => {
    const pages: CommandEntry[] = [
      { id: 'page-portfolio', label: 'Portfolio overview', hint: 'Dashboard', kind: 'Page', path: '/' },
      { id: 'page-tenants', label: 'All tenants', hint: 'Tenants', kind: 'Page', path: '/tenants' },
      { id: 'page-users', label: 'Users', hint: 'Identity', kind: 'Page', path: `/t/${current.id}/users` },
      { id: 'page-admins', label: 'Administrators', hint: 'Identity', kind: 'Page', path: `/t/${current.id}/users?role=Global%20Administrator` },
      { id: 'page-invitations', label: 'Invitations', hint: 'Onboarding', kind: 'Page', path: `/t/${current.id}/invitations` },
      { id: 'page-licenses', label: 'Licensing', hint: 'Resources', kind: 'Page', path: `/t/${current.id}/licenses` },
      { id: 'page-domains', label: 'Domains', hint: 'Resources', kind: 'Page', path: `/t/${current.id}/domains` },
      { id: 'page-apps', label: 'Applications', hint: 'Resources', kind: 'Page', path: `/t/${current.id}/apps` },
      { id: 'page-alerts', label: 'Alerts', hint: 'Insights', kind: 'Page', path: '/alerts' },
      { id: 'page-reports', label: 'Reports', hint: 'Insights', kind: 'Page', path: '/reports' },
      { id: 'page-operations', label: 'Operations', hint: 'Jobs and audit', kind: 'Page', path: '/operations' },
      { id: 'page-settings', label: 'Settings', hint: 'System', kind: 'Page', path: '/settings' },
    ]
    const tenantEntries: CommandEntry[] = tenants.map((tenant) => ({
      id: `tenant-${tenant.id}`,
      label: tenant.name,
      hint: tenant.domain,
      kind: 'Tenant',
      path: `/tenants/${tenant.id}`,
    }))
    const actions: CommandEntry[] = [
      { id: 'action-theme', label: 'Toggle theme', hint: 'Appearance (Light / Dark)', kind: 'Action', action: onToggleTheme },
      { id: 'action-mica', label: 'Toggle Mica surface', hint: 'Surface style (Classic / Mica)', kind: 'Action', action: onToggleSurface },
      { id: 'action-lang', label: 'Switch language', hint: 'Interface (中文 / EN)', kind: 'Action', action: onToggleLang },
      { id: 'action-sidebar', label: 'Toggle sidebar', hint: 'Layout', kind: 'Action', action: onToggleSidebar },
    ]
    return [...pages, ...tenantEntries, ...actions]
  }, [current.id, tenants, onToggleTheme, onToggleSurface, onToggleLang, onToggleSidebar])

  const results = useMemo(() => filterCommandEntries(entries, query, 12), [entries, query])

  useEffect(() => {
    if (!open) {
      setQuery('')
      setActiveIndex(0)
    }
  }, [open])

  useEffect(() => {
    setActiveIndex(0)
  }, [query])

  const executeItem = (item: CommandEntry) => {
    if (item.action) {
      item.action()
    } else if (item.path) {
      navigate(item.path)
    }
    onClose()
  }

  if (!open) return null
  return (
    <div
      className="command-overlay"
      onMouseDown={(event) => event.target === event.currentTarget && onClose()}
      onKeyDown={(event) => {
        if (event.key !== 'Tab' || !dialogRef.current) return
        const focusables = dialogRef.current.querySelectorAll<HTMLElement>('input, button:not([disabled])')
        if (!focusables.length) return
        const first = focusables[0]
        const last = focusables[focusables.length - 1]
        if (event.shiftKey && document.activeElement === first) {
          event.preventDefault()
          last.focus()
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault()
          first.focus()
        }
      }}
    >
      <div ref={dialogRef} className="command" role="dialog" aria-modal="true" aria-label="Command palette">
        <div className="command-input">
          <Search size={18} />
          <input
            autoFocus
            role="combobox"
            aria-autocomplete="list"
            aria-haspopup="listbox"
            aria-expanded="true"
            aria-controls="command-palette-list"
            aria-activedescendant={results[activeIndex]?.id}
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'ArrowDown') {
                event.preventDefault()
                setActiveIndex((idx) => (results.length ? (idx + 1) % results.length : 0))
              } else if (event.key === 'ArrowUp') {
                event.preventDefault()
                setActiveIndex((idx) => (results.length ? (idx - 1 + results.length) % results.length : 0))
              } else if (event.key === 'Enter' && results[activeIndex]) {
                event.preventDefault()
                executeItem(results[activeIndex])
              }
            }}
            placeholder="Search pages, tenants, and quick actions..."
          />
          <kbd>Esc</kbd>
        </div>
        <div id="command-palette-list" className="command-results" role="listbox">
          {results.map((item, idx) => (
            <button
              key={item.id}
              id={item.id}
              role="option"
              aria-selected={idx === activeIndex}
              className={classNames('command-item', idx === activeIndex && 'command-item-active')}
              onMouseEnter={() => setActiveIndex(idx)}
              onClick={() => executeItem(item)}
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
  const { resolved, toggle, surface, toggleSurface } = useTheme()
  const { lang, toggle: toggleLang } = useLanguage()
  const { source } = useData()
  const { items: notifications, unread, refresh: refreshNotifications, markRead, markAll } = useNotifications()
  const { jobs } = useJobs()
  const runningJobs = jobs.filter((job) => job.status === 'RUNNING' || job.status === 'QUEUED').length
  const { user, logout, role, canWrite } = useAuth()
  const { push } = useToast()
  const location = useLocation()
  const navigate = useNavigate()
  const [collapsed, setCollapsed] = useState(() => safeStorageGet('o365-sidebar-collapsed') === '1')
  const [mobileOpen, setMobileOpen] = useState(false)
  const [commandOpen, setCommandOpen] = useState(false)
  const [notificationsOpen, setNotificationsOpen] = useState(false)
  const notificationRef = useRef<HTMLDivElement>(null)
  const searchTriggerRef = useRef<HTMLButtonElement>(null)

  const toggleSidebar = () => {
    setCollapsed((prev) => {
      const next = !prev
      safeStorageSet('o365-sidebar-collapsed', next ? '1' : '0')
      return next
    })
  }

  const closeCommand = () => {
    setCommandOpen(false)
    requestAnimationFrame(() => searchTriggerRef.current?.focus())
  }

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        if (commandOpen) {
          closeCommand()
        } else {
          setCommandOpen(true)
        }
      }
      if (event.key === 'Escape') {
        if (commandOpen) closeCommand()
        setNotificationsOpen(false)
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [commandOpen])

  useEffect(() => {
    if (!notificationsOpen) return
    const onPointerDown = (event: MouseEvent) => {
      if (notificationRef.current && !notificationRef.current.contains(event.target as Node)) {
        setNotificationsOpen(false)
      }
    }
    window.addEventListener('mousedown', onPointerDown)
    return () => window.removeEventListener('mousedown', onPointerDown)
  }, [notificationsOpen])

  useEffect(() => {
    setMobileOpen(false)
  }, [location.pathname])

  const breadcrumb = useMemo(() => resolveRouteBreadcrumb(location.pathname, location.search), [location.pathname, location.search])

  const resolvePath = (path: string) => path.replace(':tenantId', current.id)
  const isActive = (path: string) => {
    const resolvedPath = resolvePath(path)
    const [base, query] = resolvedPath.split('?')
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
          <button className="icon-btn sidebar-collapse" onClick={toggleSidebar} aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}>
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
            <span className={`env-source ${source === 'backend' ? 'env-live' : 'env-mock'}`}>{source === 'mock' ? 'MOCK' : 'API'}</span>
            <span className="env-version">v2.1.1</span>
          </div>
          <div className="sidebar-user">
            <Avatar initials={(user?.username ?? '?').slice(0, 2).toUpperCase()} color="#5C2D91" size="sm" />
            <span>
              <strong>{user?.username ?? '—'}</strong>
              <small>{source === 'backend' ? `Backend · ${role}` : 'Mock session'}</small>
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
            <button ref={searchTriggerRef} className="search-trigger" onClick={() => setCommandOpen(true)}>
              <Search size={16} />
              <span>Search everything</span>
              <kbd>⌘K</kbd>
            </button>
            <TenantSwitcher />
            <div className="topbar-breadcrumb" aria-label="Current location">
              <span>{breadcrumb.group}</span>
              <span className="topbar-breadcrumb-sep">/</span>
              <strong>{breadcrumb.page}</strong>
            </div>
          </div>
          <div className="topbar-right">
            <div className="notification-wrap" ref={notificationRef}>
              <button
                className="icon-btn"
                onClick={() => {
                  setNotificationsOpen((value) => !value)
                  void refreshNotifications()
                }}
                aria-label="Notifications"
                aria-expanded={notificationsOpen}
              >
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
                        if (isSafeInternalHref(item.href)) navigate(item.href)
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
            <button
              className={classNames('icon-btn surface-toggle-btn', surface === 'mica' && 'surface-toggle-active')}
              onClick={toggleSurface}
              aria-label="Toggle Mica surface"
              aria-pressed={surface === 'mica'}
              title="Toggle Mica surface"
            >
              <Layers size={15} />
              <span>Mica</span>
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

      <CommandPalette
        open={commandOpen}
        onClose={closeCommand}
        onToggleTheme={toggle}
        onToggleSurface={toggleSurface}
        onToggleLang={toggleLang}
        onToggleSidebar={toggleSidebar}
      />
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
