import { describe, expect, it } from 'vitest'
import { filterCommandEntries, resolveRouteBreadcrumb, type CommandEntry } from './navigation'

describe('navigation helpers', () => {
  it('resolves route breadcrumbs across tenant and global sections', () => {
    expect(resolveRouteBreadcrumb('/', '')).toEqual({ group: 'Overview', page: 'Portfolio' })
    expect(resolveRouteBreadcrumb('/tenants', '')).toEqual({ group: 'Manage', page: 'Tenants' })
    expect(resolveRouteBreadcrumb('/tenants/42', '')).toEqual({ group: 'Manage', page: 'Tenant overview' })
    expect(resolveRouteBreadcrumb('/t/42/users', '')).toEqual({ group: 'Manage', page: 'Users' })
    expect(resolveRouteBreadcrumb('/t/42/users', '?role=Global%20Administrator')).toEqual({ group: 'Manage', page: 'Administrators' })
    expect(resolveRouteBreadcrumb('/t/42/licenses', '')).toEqual({ group: 'Resources', page: 'Licensing' })
    expect(resolveRouteBreadcrumb('/t/42/domains', '')).toEqual({ group: 'Resources', page: 'Domains' })
    expect(resolveRouteBreadcrumb('/t/42/apps', '')).toEqual({ group: 'Resources', page: 'Applications' })
    expect(resolveRouteBreadcrumb('/operations', '')).toEqual({ group: 'Insights', page: 'Operations' })
  })

  it('filters command entries by label, hint, or kind and respects limit', () => {
    const entries: CommandEntry[] = [
      { id: '1', label: 'Portfolio overview', hint: 'Dashboard', kind: 'Page', path: '/' },
      { id: '2', label: 'Contoso Corp', hint: 'contoso.onmicrosoft.com', kind: 'Tenant', path: '/tenants/1' },
      { id: '3', label: 'Toggle theme', hint: 'Appearance', kind: 'Action' },
    ]
    expect(filterCommandEntries(entries, 'contoso')).toHaveLength(1)
    expect(filterCommandEntries(entries, 'action')[0].id).toBe('3')
    expect(filterCommandEntries(entries, '', 2)).toHaveLength(2)
  })
})
