import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { apiDelete, apiGet, apiPatch, apiPost, IS_BACKEND } from '../api/client'
import { apps as mockApps, auditEvents as mockAuditEvents, domains as mockDomains, licenseSkus as mockLicenseSkus, tenants as mockTenants, users as mockUsers } from '../data/mock'
import type { AppRegistration, AuditEvent, DomainRecord, Invitation, Job, LicenseSku, NotificationItem, PlatformUser, PortfolioUsage, ReportRun, SettingItem, SettingsData, Tenant, TenantUsage, User } from '../types'

interface DataContextValue {
  tenants: Tenant[]
  archivedTenants: Tenant[]
  source: 'mock' | 'backend'
  loading: boolean
  error: string | null
  refresh: () => Promise<void>
}

const DataContext = createContext<DataContextValue | null>(null)

export function DataProvider({ children }: { children: ReactNode }) {
  const [tenants, setTenants] = useState<Tenant[]>(IS_BACKEND ? [] : mockTenants.filter((tenant) => !tenant.archived))
  const [archivedTenants, setArchivedTenants] = useState<Tenant[]>(IS_BACKEND ? [] : mockTenants.filter((tenant) => tenant.archived))
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = async () => {
    if (!IS_BACKEND) return
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: Tenant[] }>('/tenants?includeArchived=true')
      setTenants(result.data.filter((tenant) => !tenant.archived))
      setArchivedTenants(result.data.filter((tenant) => tenant.archived))
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load tenants')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void refresh()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const value = useMemo<DataContextValue>(() => ({
    tenants,
    archivedTenants,
    source: IS_BACKEND ? 'backend' : 'mock',
    loading,
    error,
    refresh,
  }), [tenants, archivedTenants, loading, error])

  return <DataContext.Provider value={value}>{children}</DataContext.Provider>
}

export function useData() {
  const ctx = useContext(DataContext)
  if (!ctx) throw new Error('useData must be used inside DataProvider')
  return ctx
}

export interface TenantUserQuery {
  page?: number
  size?: number
  q?: string
  status?: string
  role?: string
  license?: string
}

export interface TenantUserMeta {
  total: number
  page: number
  size: number
}

function useDebouncedValue<T>(value: T, delay: number): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delay)
    return () => window.clearTimeout(timer)
  }, [value, delay])
  return debounced
}

export function useTenantUsers(tenantId: string, query: TenantUserQuery = {}, enabled = true) {
  const page = Math.max(1, query.page ?? 1)
  const size = Math.min(100, Math.max(1, query.size ?? 50))
  const q = query.q ?? ''
  const status = query.status ?? ''
  const role = query.role ?? ''
  const license = query.license ?? ''
  const debouncedQ = useDebouncedValue(q, 300)

  const [users, setUsers] = useState<User[]>(IS_BACKEND ? [] : [])
  const [meta, setMeta] = useState<TenantUserMeta>({ total: 0, page, size })
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async (signal?: AbortSignal) => {
    if (!enabled || tenantId === 'none') {
      setLoading(false)
      return
    }
    if (!IS_BACKEND) {
      const needle = debouncedQ.trim().toLowerCase()
      const rows = mockUsers.filter((user) => {
        if (user.tenantId !== tenantId) return false
        if (needle && !`${user.name} ${user.upn}`.toLowerCase().includes(needle)) return false
        if (status && status !== 'all' && user.status !== status) return false
        if (role && role !== 'all' && !user.role.split(',').map((part) => part.trim()).includes(role)) return false
        if (license && license !== 'all') {
          const ids = user.licenseIds ?? []
          if (!ids.includes(license) && !user.licenses.includes(license)) return false
        }
        return true
      })
      const from = (page - 1) * size
      setUsers(rows.slice(from, from + size))
      setMeta({ total: rows.length, page, size })
      setLoading(false)
      setError(null)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const params = new URLSearchParams({ page: String(page), size: String(size) })
      if (debouncedQ.trim()) params.set('q', debouncedQ.trim())
      if (status && status !== 'all') params.set('status', status)
      if (role && role !== 'all') params.set('role', role)
      if (license && license !== 'all') params.set('license', license)
      const result = await apiGet<{ data: User[]; meta?: TenantUserMeta }>(`/tenants/${tenantId}/users?${params.toString()}`, { signal })
      setUsers(result.data)
      setMeta(result.meta ?? { total: result.data.length, page, size })
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
      setError(err instanceof Error ? err.message : 'Unable to load users')
      setUsers([])
      setMeta({ total: 0, page, size })
    } finally {
      setLoading(false)
    }
  }, [tenantId, page, size, debouncedQ, status, role, license, enabled])

  useEffect(() => {
    const controller = new AbortController()
    void refresh(controller.signal)
    return () => controller.abort()
  }, [refresh])

  return { users, setUsers, loading, error, meta, refresh }
}

export function useTenantLicenses(tenantId: string, enabled = true) {
  const [licenses, setLicenses] = useState<LicenseSku[]>(IS_BACKEND ? [] : mockLicenseSkus)
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async (signal?: AbortSignal) => {
    if (!IS_BACKEND || !enabled || tenantId === 'none') {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: LicenseSku[] }>(`/tenants/${tenantId}/licenses`, { signal })
      setLicenses(result.data)
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
      setLicenses([])
      setError(err instanceof Error ? err.message : 'Unable to load licenses')
    } finally {
      setLoading(false)
    }
  }, [tenantId, enabled])

  useEffect(() => {
    const controller = new AbortController()
    void refresh(controller.signal)
    return () => controller.abort()
  }, [refresh])

  return { licenses, loading, error, refresh }
}

export function useTenantApplications(tenantId: string, enabled = true) {
  const [applications, setApplications] = useState<AppRegistration[]>(IS_BACKEND ? [] : mockApps)
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async (signal?: AbortSignal) => {
    if (!IS_BACKEND || !enabled || tenantId === 'none') {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: AppRegistration[] }>(`/tenants/${tenantId}/applications`, { signal })
      setApplications(result.data)
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
      setApplications([])
      setError(err instanceof Error ? err.message : 'Unable to load applications')
    } finally {
      setLoading(false)
    }
  }, [tenantId, enabled])

  useEffect(() => {
    const controller = new AbortController()
    void refresh(controller.signal)
    return () => controller.abort()
  }, [refresh])

  return { applications, loading, error, refresh }
}

export function useTenantDomains(tenantId: string, enabled = true) {
  const [domains, setDomains] = useState<DomainRecord[]>(IS_BACKEND ? [] : mockDomains)
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async (signal?: AbortSignal) => {
    if (!IS_BACKEND || !enabled || tenantId === 'none') {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: DomainRecord[] }>(`/tenants/${tenantId}/domains`, { signal })
      setDomains(result.data)
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
      setDomains([])
      setError(err instanceof Error ? err.message : 'Unable to load domains')
    } finally {
      setLoading(false)
    }
  }, [tenantId, enabled])

  useEffect(() => {
    const controller = new AbortController()
    void refresh(controller.signal)
    return () => controller.abort()
  }, [refresh])

  return { domains, loading, error, refresh }
}

function auditTime(value: string | number | undefined): string {
  if (value === undefined || value === null || value === '') return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return String(value)
  return date.toLocaleString()
}

export interface AuditQuery {
  tenantId?: string
  actor?: string
  action?: string
  target?: string
  page?: number
  size?: number
}

export function useAuditEvents(query: AuditQuery = {}) {
  const { tenantId = '', actor = '', action = '', target = '', page = 1, size = 20 } = query
  const [events, setEvents] = useState<AuditEvent[]>(IS_BACKEND ? [] : mockAuditEvents)
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)
  const [meta, setMeta] = useState<{ total: number; page: number; size: number }>({ total: 0, page, size })

  const refresh = useCallback(async (signal?: AbortSignal) => {
    if (!IS_BACKEND || tenantId === 'none') {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const params = new URLSearchParams({ page: String(page), size: String(size) })
      if (tenantId) params.set('tenantId', tenantId)
      if (actor) params.set('actor', actor)
      if (action) params.set('action', action)
      if (target) params.set('target', target)
      const result = await apiGet<{ data: Array<AuditEvent & { createdAt?: string | number }>; meta?: { total?: number; page?: number; size?: number } }>(`/audit?${params.toString()}`, { signal })
      setEvents(result.data.map((event) => ({ ...event, time: auditTime(event.createdAt) })))
      setMeta({ total: result.meta?.total ?? result.data.length, page, size })
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return
      setError(err instanceof Error ? err.message : 'Unable to load audit events')
      setEvents([])
      setMeta({ total: 0, page, size })
    } finally {
      setLoading(false)
    }
  }, [tenantId, actor, action, target, page, size])

  useEffect(() => {
    const controller = new AbortController()
    void refresh(controller.signal)
    return () => controller.abort()
  }, [refresh])

  return { events, loading, error, meta, refresh }
}

export function useNotifications() {
  const [items, setItems] = useState<NotificationItem[]>([])
  const [unread, setUnread] = useState(0)
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND) {
      setItems([])
      setUnread(0)
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: Array<NotificationItem & { time?: string | number }>; meta?: { unread?: number } }>('/notifications')
      const rows = result.data.map((item) => ({ ...item, time: auditTime(item.time) }))
      setItems(rows)
      setUnread(result.meta?.unread ?? rows.filter((item) => !item.read).length)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load alerts')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void refresh()
  }, [refresh])

  const markRead = useCallback(async (ids: string[]) => {
    if (!IS_BACKEND || !ids.length) return
    const result = await apiPost<{ data: NotificationItem[]; meta?: { unread?: number } }>('/notifications/read', { ids })
    setItems(result.data.map((item) => ({ ...item, time: auditTime(item.time) })))
    setUnread(result.meta?.unread ?? result.data.filter((item) => !item.read).length)
  }, [])

  const markAll = useCallback(async () => {
    if (!IS_BACKEND) return
    const result = await apiPost<{ data: NotificationItem[]; meta?: { unread?: number } }>('/notifications/read-all', {})
    setItems(result.data.map((item) => ({ ...item, time: auditTime(item.time) })))
    setUnread(result.meta?.unread ?? 0)
  }, [])

  return { items, unread, loading, error, refresh, markRead, markAll }
}

export function useJobs(tenantId?: string) {
  const [jobs, setJobs] = useState<Job[]>([])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND) {
      setJobs([])
      setLoading(false)
      return
    }
    try {
      const params = new URLSearchParams({ page: '1', size: '100' })
      if (tenantId) params.set('tenantId', tenantId)
      const result = await apiGet<{ data: Job[] }>(`/jobs?${params.toString()}`)
      setJobs(result.data)
      setError(null)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load jobs')
    } finally {
      setLoading(false)
    }
  }, [tenantId])

  useEffect(() => {
    let cancelled = false
    let timer = 0
    const poll = async () => {
      if (cancelled) return
      if (document.visibilityState === 'visible') {
        await refresh()
      }
      if (!cancelled) {
        const delay = document.visibilityState === 'visible' ? 5000 : 15000
        timer = window.setTimeout(() => { void poll() }, delay)
      }
    }
    void poll()
    const onVis = () => {
      if (document.visibilityState === 'visible' && !cancelled) {
        window.clearTimeout(timer)
        void poll()
      }
    }
    document.addEventListener('visibilitychange', onVis)
    return () => {
      cancelled = true
      window.clearTimeout(timer)
      document.removeEventListener('visibilitychange', onVis)
    }
  }, [refresh])

  const cancel = useCallback(async (id: string) => {
    await apiPost(`/jobs/${id}/cancel`)
    await refresh()
  }, [refresh])

  const retry = useCallback(async (id: string) => {
    await apiPost(`/jobs/${id}/retry`)
    await refresh()
  }, [refresh])

  const remove = useCallback(async (id: string) => {
    await apiDelete(`/jobs/${id}`)
    await refresh()
  }, [refresh])

  return { jobs, loading, error, refresh, cancel, retry, remove }
}

export function useTenantInvitations(tenantId: string) {
  const [invitations, setInvitations] = useState<Invitation[]>(IS_BACKEND ? [] : [])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND) return
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: Invitation[] }>(`/tenants/${tenantId}/invitations`)
      setInvitations(result.data)
    } catch (err) {
      setInvitations([])
      setError(err instanceof Error ? err.message : 'Unable to load invitations')
    } finally {
      setLoading(false)
    }
  }, [tenantId])

  useEffect(() => {
    void refresh()
  }, [refresh])

  const create = useCallback(async (body: { count: number; licenses: string[]; startDt?: string; endDt?: string; suffix?: string }) => {
    if (!IS_BACKEND) return []
    const result = await apiPost<{ data: Invitation[] }>(`/tenants/${tenantId}/invitations`, body)
    await refresh()
    return result.data
  }, [tenantId, refresh])

  const revoke = useCallback(async (id: string) => {
    if (!IS_BACKEND) return
    await apiPost(`/tenants/${tenantId}/invitations/${id}/revoke`)
    await refresh()
  }, [tenantId, refresh])

  return { invitations, loading, error, refresh, create, revoke }
}

export function useSettings() {
  const [settings, setSettings] = useState<SettingsData | null>(null)
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND) {
      setLoading(false)
      return
    }
    try {
      const result = await apiGet<{ data: SettingsData }>('/settings')
      setSettings(result.data)
      setError(null)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load settings')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void refresh()
  }, [refresh])

  const save = useCallback(async (items: SettingItem[]) => {
    if (!IS_BACKEND) return
    const result = await apiPatch<{ data: SettingsData }>('/settings', { items })
    setSettings(result.data)
  }, [])

  const reset = useCallback(async () => {
    if (!IS_BACKEND) return false
    const result = await apiPost<{ data: { ok: boolean } }>('/settings/reset', {})
    await refresh()
    return result.data.ok
  }, [refresh])

  return { settings, loading, error, refresh, save, reset }
}

export function useReports() {
  const [reports, setReports] = useState<ReportRun[]>([])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND) {
      setLoading(false)
      return
    }
    setError(null)
    try {
      const result = await apiGet<{ data: ReportRun[] }>('/reports')
      setReports(result.data)
    } catch (err) {
      setReports([])
      setError(err instanceof Error ? err.message : 'Unable to load reports')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void refresh()
  }, [refresh])

  const runHealthReport = useCallback(async () => {
    if (!IS_BACKEND) return null
    const result = await apiPost<{ data: Job }>('/reports/run', {})
    window.setTimeout(() => { void refresh() }, 2500)
    return result.data
  }, [refresh])

  return { reports, loading, error, refresh, runHealthReport }
}

export interface PortfolioHistoryPoint {
  date: string
  users: number
  admins: number
  licenseUsed: number
  licenseTotal: number
}

export function usePortfolioHistory(days = 30) {
  const [history, setHistory] = useState<PortfolioHistoryPoint[]>([])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!IS_BACKEND) {
      setLoading(false)
      return
    }
    let active = true
    setLoading(true)
    setError(null)
    apiGet<{ data: PortfolioHistoryPoint[] }>(`/overview/history?days=${days}`)
      .then((result) => { if (active) setHistory(result.data) })
      .catch((err) => {
        if (active) {
          setHistory([])
          setError(err instanceof Error ? err.message : 'Unable to load portfolio history')
        }
      })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [days])

  return { history, loading, error }
}

export interface TenantHistoryPoint {
  date: string
  users: number
  admins: number
  licenseUsed: number
  licenseTotal: number
  domainsVerified: number
  domainsTotal: number
}

export function useTenantHistory(tenantId: string, days = 30) {
  const [history, setHistory] = useState<TenantHistoryPoint[]>([])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!IS_BACKEND) {
      setLoading(false)
      return
    }
    let active = true
    setLoading(true)
    setError(null)
    apiGet<{ data: TenantHistoryPoint[] }>(`/tenants/${tenantId}/metrics/history?days=${days}`)
      .then((result) => { if (active) setHistory(result.data) })
      .catch((err) => {
        if (active) {
          setHistory([])
          setError(err instanceof Error ? err.message : 'Unable to load tenant history')
        }
      })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tenantId, days])

  return { history, loading, error }
}


export function usePlatformUsers(enabled = true) {
  const [users, setUsers] = useState<PlatformUser[]>([])
  const [loading, setLoading] = useState(IS_BACKEND)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND || !enabled) {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: PlatformUser[] }>('/platform/users')
      setUsers(result.data)
    } catch (err) {
      setUsers([])
      setError(err instanceof Error ? err.message : 'Unable to load platform users')
    } finally {
      setLoading(false)
    }
  }, [enabled])

  useEffect(() => {
    void refresh()
  }, [refresh])

  const create = useCallback(async (body: { username: string; password: string; role: PlatformUser['role'] }) => {
    if (!IS_BACKEND) return null
    const result = await apiPost<{ data: PlatformUser }>('/platform/users', body)
    await refresh()
    return result.data
  }, [refresh])

  const updateUser = useCallback(async (seqNo: number, body: { role?: PlatformUser['role']; enabled?: boolean; password?: string }) => {
    if (!IS_BACKEND) return null
    const result = await apiPatch<{ data: PlatformUser }>(`/platform/users/${seqNo}`, body)
    await refresh()
    return result.data
  }, [refresh])

  const deleteUser = useCallback(async (seqNo: number) => {
    if (!IS_BACKEND) return false
    await apiDelete(`/platform/users/${seqNo}`)
    await refresh()
    return true
  }, [refresh])

  return { users, loading, error, refresh, create, updateUser, deleteUser }
}


export function useTenantUsage(tenantId: string, enabled = true) {
  const [usage, setUsage] = useState<TenantUsage | null>(null)
  const [loading, setLoading] = useState(IS_BACKEND && enabled)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND || !enabled) {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: TenantUsage }>(`/tenants/${tenantId}/usage`)
      setUsage(result.data)
    } catch (err) {
      setUsage(null)
      setError(err instanceof Error ? err.message : 'Unable to load usage reports')
    } finally {
      setLoading(false)
    }
  }, [tenantId, enabled])

  useEffect(() => {
    void refresh()
  }, [refresh])

  return { usage, loading, error, refresh }
}

export function usePortfolioUsage(enabled = true) {
  const [usage, setUsage] = useState<PortfolioUsage | null>(null)
  const [loading, setLoading] = useState(IS_BACKEND && enabled)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    if (!IS_BACKEND || !enabled) {
      setLoading(false)
      return
    }
    setLoading(true)
    setError(null)
    try {
      const result = await apiGet<{ data: PortfolioUsage }>('/overview/usage')
      setUsage(result.data)
    } catch (err) {
      setUsage(null)
      setError(err instanceof Error ? err.message : 'Unable to load portfolio usage')
    } finally {
      setLoading(false)
    }
  }, [enabled])

  useEffect(() => {
    void refresh()
  }, [refresh])

  return { usage, loading, error, refresh }
}
