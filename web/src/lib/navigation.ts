import { zh } from './i18n-zh'

export interface CommandEntry {
  id: string
  label: string
  hint: string
  kind: 'Page' | 'Tenant' | 'Action'
  path?: string
  action?: () => void
}

export function filterCommandEntries(entries: CommandEntry[], query: string, limit = 10): CommandEntry[] {
  const q = query.trim().toLowerCase()
  if (!q) return entries.slice(0, limit)
  return entries
    .filter((entry) => {
      const haystack = `${entry.label} ${entry.hint} ${entry.kind} ${zh[entry.label] ?? ''} ${zh[entry.hint] ?? ''} ${zh[entry.kind] ?? ''}`.toLowerCase()
      return haystack.includes(q)
    })
    .slice(0, limit)
}

export function resolveRouteBreadcrumb(pathname: string, search: string): { group: string; page: string } {
  if (pathname === '/') return { group: 'Overview', page: 'Portfolio' }
  if (pathname === '/tenants') return { group: 'Manage', page: 'Tenants' }
  if (pathname.startsWith('/tenants/')) return { group: 'Manage', page: 'Tenant overview' }
  if (pathname.includes('/users')) {
    const role = new URLSearchParams(search).get('role')
    return { group: 'Manage', page: role ? 'Administrators' : 'Users' }
  }
  if (pathname.includes('/invitations')) return { group: 'Manage', page: 'Invitations' }
  if (pathname.includes('/licenses')) return { group: 'Resources', page: 'Licensing' }
  if (pathname.includes('/domains')) return { group: 'Resources', page: 'Domains' }
  if (pathname.includes('/apps')) return { group: 'Resources', page: 'Applications' }
  if (pathname.startsWith('/alerts')) return { group: 'Insights', page: 'Alerts' }
  if (pathname.startsWith('/reports')) return { group: 'Insights', page: 'Reports' }
  if (pathname.startsWith('/operations')) return { group: 'Insights', page: 'Operations' }
  if (pathname.startsWith('/settings')) return { group: 'Settings', page: 'Settings' }
  return { group: 'Overview', page: 'Portfolio' }
}
