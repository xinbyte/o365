import type {
  Alert,
  AppRegistration,
  AuditEvent,
  DomainRecord,
  Invitation,
  LicenseSku,
  Tenant,
  User,
} from '../types'

export const tenants: Tenant[] = [
  {
    id: 'contoso',
    name: 'Contoso',
    domain: 'contoso.onmicrosoft.com',
    tenantId: '8f2c4d1a-7b3e-4e91-9c2a-1d5f8a6b0c31',
    health: 92,
    healthTone: 'healthy',
    status: 'Active',
    users: 2140,
    admins: 6,
    licenseUsed: 1820,
    licenseTotal: 2250,
    domainsVerified: 4,
    domainsTotal: 4,
    secretDays: 86,
    lastSync: '2 min ago',
    tags: ['Healthy', 'SPO available'],
    initials: 'CO',
    color: '#0F6CBD',
  },
  {
    id: 'fabrikam',
    name: 'Fabrikam',
    domain: 'fabrikam.onmicrosoft.com',
    tenantId: '3a7e9b2c-1d4f-4a88-b6c5-9e0d2f7a8b12',
    health: 74,
    healthTone: 'warning',
    status: 'Active',
    users: 1280,
    admins: 2,
    licenseUsed: 980,
    licenseTotal: 1200,
    domainsVerified: 3,
    domainsTotal: 4,
    secretDays: 12,
    lastSync: '8 min ago',
    tags: ['Secret expiring', 'Domain unverified'],
    initials: 'FA',
    color: '#8764B8',
  },
  {
    id: 'northwind',
    name: 'Northwind',
    domain: 'northwind.onmicrosoft.com',
    tenantId: 'c5d1f8a4-2b6e-4c73-8f10-7a9d3e5b2c64',
    health: 48,
    healthTone: 'critical',
    status: 'Active',
    users: 640,
    admins: 0,
    licenseUsed: 520,
    licenseTotal: 600,
    domainsVerified: 2,
    domainsTotal: 3,
    secretDays: -3,
    lastSync: '1 h ago',
    tags: ['No admin', 'Secret expired'],
    initials: 'NO',
    color: '#C50F1F',
  },
  {
    id: 'adventure',
    name: 'Adventure Works',
    domain: 'adventureworks.onmicrosoft.com',
    tenantId: 'e1b4a9c7-5d2f-4a16-9c83-6f0b7d2e4a95',
    health: 88,
    healthTone: 'healthy',
    status: 'Active',
    users: 1860,
    admins: 4,
    licenseUsed: 1420,
    licenseTotal: 1700,
    domainsVerified: 5,
    domainsTotal: 5,
    secretDays: 64,
    lastSync: '11 min ago',
    tags: ['Healthy'],
    initials: 'AW',
    color: '#038387',
  },
  {
    id: 'tailspin',
    name: 'Tailspin Toys',
    domain: 'tailspintoys.onmicrosoft.com',
    tenantId: '7d3c8f1e-9a4b-4e27-b5d6-2c8f0a7e6b43',
    health: 66,
    healthTone: 'warning',
    status: 'Active',
    users: 920,
    admins: 1,
    licenseUsed: 870,
    licenseTotal: 900,
    domainsVerified: 2,
    domainsTotal: 2,
    secretDays: 28,
    lastSync: '22 min ago',
    tags: ['License exhausted', 'Single admin'],
    initials: 'TT',
    color: '#F7630C',
  },
  {
    id: 'woodgrove',
    name: 'Woodgrove Bank',
    domain: 'woodgrovebank.onmicrosoft.com',
    tenantId: 'a9f2d6b8-4c1e-4f73-8a20-5d7c3e9b1f68',
    health: 95,
    healthTone: 'healthy',
    status: 'Active',
    users: 3420,
    admins: 8,
    licenseUsed: 2760,
    licenseTotal: 3400,
    domainsVerified: 6,
    domainsTotal: 6,
    secretDays: 142,
    lastSync: '1 min ago',
    tags: ['Healthy', 'SPO available'],
    initials: 'WB',
    color: '#107C10',
  },
  {
    id: 'litware',
    name: 'Litware',
    domain: 'litware.onmicrosoft.com',
    tenantId: 'b6e8c3a1-7f2d-4b95-9e40-1a8c5d3f7b29',
    health: 55,
    healthTone: 'critical',
    status: 'Suspended',
    users: 410,
    admins: 1,
    licenseUsed: 390,
    licenseTotal: 500,
    domainsVerified: 1,
    domainsTotal: 3,
    secretDays: 5,
    lastSync: '3 h ago',
    tags: ['Suspended', 'SPO down'],
    initials: 'LI',
    color: '#C50F1F',
  },
  {
    id: 'proseware',
    name: 'Proseware',
    domain: 'proseware.onmicrosoft.com',
    tenantId: 'f4a7b2d9-6c3e-4a18-8b75-2e9f0c6d4a31',
    health: 90,
    healthTone: 'healthy',
    status: 'Active',
    users: 760,
    admins: 3,
    licenseUsed: 610,
    licenseTotal: 800,
    domainsVerified: 3,
    domainsTotal: 3,
    secretDays: 118,
    lastSync: '6 min ago',
    tags: ['Healthy'],
    initials: 'PR',
    color: '#8764B8',
  },
]

const firstNames = [
  'Alice', 'Bob', 'Chloe', 'David', 'Elena', 'Frank', 'Grace', 'Henry',
  'Iris', 'James', 'Kira', 'Liam', 'Maya', 'Noah', 'Olivia', 'Peter',
  'Quinn', 'Rina', 'Sam', 'Tina', 'Uma', 'Victor', 'Wendy', 'Xavier',
]
const lastNames = [
  'Chen', 'Li', 'Wang', 'Smith', 'Garcia', 'Kim', 'Muller', 'Patel',
  'Rossi', 'Tanaka', 'Novak', 'Silva', 'Brown', 'Wilson', 'Lee', 'Martin',
]
const locations = ['US', 'CN', 'JP', 'DE', 'GB', 'SG', 'AU', 'CA']
const licensePool = ['E3', 'E5', 'A1', 'A3', 'Business Premium', 'Exchange Online']
const rolePool = ['—', '—', '—', 'Global Administrator', 'User Administrator', 'Privileged Role Administrator']
const avatarColors = ['#0F6CBD', '#8764B8', '#038387', '#107C10', '#F7630C', '#C50F1F', '#5C2D91', '#005A9E']

function initials(name: string) {
  return name.split(' ').map((p) => p[0]).slice(0, 2).join('')
}

export const users: User[] = tenants.flatMap((tenant, tIndex) =>
  Array.from({ length: 10 }, (_, i) => {
    const name = `${firstNames[(tIndex * 7 + i) % firstNames.length]} ${lastNames[(tIndex * 5 + i * 3) % lastNames.length]}`
    const status = i % 9 === 0 ? 'Disabled' : i % 13 === 0 ? 'Pending' : i % 11 === 0 ? 'Guest' : 'Enabled'
    const licenseCount = i % 4 === 0 ? 0 : (i % 3) + 1
    const licenses = Array.from({ length: licenseCount }, (_, n) => licensePool[(i + n) % licensePool.length])
    return {
      id: `${tenant.id}-u${i + 1}`,
      tenantId: tenant.id,
      name,
      upn: `${name.toLowerCase().replace(' ', '.')}@${tenant.domain.replace('.onmicrosoft.com', '.com')}`,
      status,
      licenses,
      role: rolePool[(i + tIndex) % rolePool.length],
      location: locations[(i + tIndex) % locations.length],
      lastSignIn: i % 7 === 0 ? 'Never' : `${(i % 12) + 1}h ago`,
      created: `2025-${String((i % 12) + 1).padStart(2, '0')}-${String((i % 25) + 1).padStart(2, '0')}`,
      initials: initials(name),
      color: avatarColors[(i + tIndex) % avatarColors.length],
    } satisfies User
  }),
)

export const alerts: Alert[] = [
  {
    id: 'a1',
    severity: 'critical',
    title: 'No active Global Administrator',
    tenant: 'Northwind',
    detail: 'The last Global Administrator was disabled 3 hours ago.',
    time: '12 min ago',
  },
  {
    id: 'a2',
    severity: 'critical',
    title: 'App secret expired',
    tenant: 'Northwind',
    detail: 'Graph validation has been failing since 09:14 UTC.',
    time: '1 h ago',
  },
  {
    id: 'a3',
    severity: 'warning',
    title: 'Secret expires in 12 days',
    tenant: 'Fabrikam',
    detail: 'Rotate the credential before 26 Nov to avoid an outage.',
    time: '2 h ago',
  },
  {
    id: 'a4',
    severity: 'warning',
    title: 'License pool nearly exhausted',
    tenant: 'Tailspin Toys',
    detail: '30 seats remain (3.3%). Consider reclaiming disabled users.',
    time: '4 h ago',
  },
  {
    id: 'a5',
    severity: 'warning',
    title: 'Domain verification pending',
    tenant: 'Fabrikam',
    detail: 'TXT record for fabrikam.com was not found.',
    time: '6 h ago',
  },
  {
    id: 'a6',
    severity: 'info',
    title: 'Bulk user import completed',
    tenant: 'Contoso',
    detail: '48 users created, 2 skipped due to duplicate UPNs.',
    time: '8 h ago',
  },
]

export const auditEvents: AuditEvent[] = [
  { id: 'e1', actor: 'Mia Chen', action: 'Rotated app secret', target: 'Contoso Graph App', tenant: 'Contoso', time: '10:42', result: 'success' },
  { id: 'e2', actor: 'System', action: 'Generated tenant health report', target: 'All tenants', tenant: 'Portfolio', time: '10:30', result: 'success' },
  { id: 'e3', actor: 'Noah Li', action: 'Disabled user', target: 'chen.wei@fabrikam.com', tenant: 'Fabrikam', time: '10:12', result: 'success' },
  { id: 'e4', actor: 'Mia Chen', action: 'Promoted user to Global Administrator', target: 'alice.chen@contoso.com', tenant: 'Contoso', time: '09:58', result: 'success' },
  { id: 'e5', actor: 'System', action: 'Graph validation failed', target: 'Northwind Graph App', tenant: 'Northwind', time: '09:14', result: 'failed' },
  { id: 'e6', actor: 'Grace Wang', action: 'Created 20 users', target: 'Bulk import', tenant: 'Woodgrove Bank', time: '08:47', result: 'success' },
  { id: 'e7', actor: 'System', action: 'Domain verification failed', target: 'fabrikam.com', tenant: 'Fabrikam', time: '08:20', result: 'failed' },
  { id: 'e8', actor: 'Peter Kim', action: 'Exported license report', target: 'License consumption', tenant: 'Contoso', time: '07:55', result: 'success' },
]

export const licenseSkus: LicenseSku[] = [
  { id: 'sku-e3', name: 'Microsoft 365 E3', total: 5400, assigned: 4210, status: 'Enabled' },
  { id: 'sku-e5', name: 'Microsoft 365 E5', total: 1800, assigned: 1540, status: 'Enabled' },
  { id: 'sku-a3', name: 'Microsoft 365 A3', total: 1200, assigned: 880, status: 'Enabled' },
  { id: 'sku-a1', name: 'Microsoft 365 A1', total: 900, assigned: 760, status: 'Warning' },
  { id: 'sku-bp', name: 'Business Premium', total: 600, assigned: 588, status: 'Warning' },
  { id: 'sku-exo', name: 'Exchange Online', total: 400, assigned: 0, status: 'Suspended' },
]

export const domains: DomainRecord[] = [
  { id: 'd1', domain: 'contoso.com', tenant: 'Contoso', status: 'Verified', type: 'Custom', dns: 'TXT · MS=ms12345678', cloudflare: true },
  { id: 'd2', domain: 'contoso.onmicrosoft.com', tenant: 'Contoso', status: 'Verified', type: 'Default', dns: '—', cloudflare: false },
  { id: 'd3', domain: 'fabrikam.com', tenant: 'Fabrikam', status: 'Unverified', type: 'Custom', dns: 'TXT · MS=ms87654321', cloudflare: true },
  { id: 'd4', domain: 'northwind.com', tenant: 'Northwind', status: 'Pending', type: 'Custom', dns: 'TXT · MS=ms11223344', cloudflare: false },
  { id: 'd5', domain: 'litware.com', tenant: 'Litware', status: 'Deleting', type: 'Custom', dns: 'TXT · MS=ms55667788', cloudflare: false },
]

export const apps: AppRegistration[] = [
  { id: 'app1', name: 'Contoso Graph Automation', tenant: 'Contoso', appId: 'f8048a1a-06b9-477f-1fe7-ae0e1d5cd082', secretDays: 86, permissions: 9, missing: 0, lastValidated: '2 min ago' },
  { id: 'app2', name: 'Fabrikam Graph Automation', tenant: 'Fabrikam', appId: 'b7e2c9a4-3d1f-4a88-9c60-2e5f7a1b8d43', secretDays: 12, permissions: 8, missing: 1, lastValidated: '8 min ago' },
  { id: 'app3', name: 'Northwind Graph Automation', tenant: 'Northwind', appId: '7d3c8f1e-9a4b-4e27-b5d6-2c8f0a7e6b43', secretDays: -3, permissions: 7, missing: 2, lastValidated: '1 h ago' },
  { id: 'app4', name: 'Woodgrove Graph Automation', tenant: 'Woodgrove Bank', appId: 'a9f2d6b8-4c1e-4f73-8a20-5d7c3e9b1f68', secretDays: 142, permissions: 9, missing: 0, lastValidated: '1 min ago' },
]

export const invitations: Invitation[] = [
  { id: 'i1', code: 'O365-7F2K-9QX1', tenant: 'Contoso', licenses: 'E3 · 2 seats', status: 'Active', validUntil: '2026-12-01' },
  { id: 'i2', code: 'O365-4M8P-2LZ6', tenant: 'Fabrikam', licenses: 'A3 · 5 seats', status: 'Used', validUntil: '2026-11-20' },
  { id: 'i3', code: 'O365-1C9R-6TW3', tenant: 'Contoso', licenses: 'E5 · 1 seat', status: 'Expired', validUntil: '2026-10-30' },
  { id: 'i4', code: 'O365-8B3N-5VK7', tenant: 'Proseware', licenses: 'E3 · 3 seats', status: 'Revoked', validUntil: '2026-12-15' },
  { id: 'i5', code: 'O365-6H2D-4JS9', tenant: 'Northwind', licenses: 'A1 · 10 seats', status: 'Error', validUntil: '2026-11-18' },
]

export const licenseTrend = [
  { month: 'Jan', assigned: 4120, available: 1480 },
  { month: 'Feb', assigned: 4380, available: 1320 },
  { month: 'Mar', assigned: 4610, available: 1190 },
  { month: 'Apr', assigned: 4890, available: 1010 },
  { month: 'May', assigned: 5120, available: 880 },
  { month: 'Jun', assigned: 5360, available: 740 },
  { month: 'Jul', assigned: 5580, available: 620 },
  { month: 'Aug', assigned: 5810, available: 490 },
  { month: 'Sep', assigned: 6040, available: 360 },
  { month: 'Oct', assigned: 6280, available: 220 },
  { month: 'Nov', assigned: 6480, available: 120 },
  { month: 'Dec', assigned: 6620, available: 80 },
]

export const userGrowth = [
  { month: 'Jan', active: 7200, disabled: 480 },
  { month: 'Feb', active: 7420, disabled: 510 },
  { month: 'Mar', active: 7690, disabled: 540 },
  { month: 'Apr', active: 7910, disabled: 500 },
  { month: 'May', active: 8180, disabled: 560 },
  { month: 'Jun', active: 8410, disabled: 590 },
  { month: 'Jul', active: 8620, disabled: 620 },
  { month: 'Aug', active: 8890, disabled: 610 },
  { month: 'Sep', active: 9120, disabled: 660 },
  { month: 'Oct', active: 9380, disabled: 690 },
  { month: 'Nov', active: 9610, disabled: 710 },
  { month: 'Dec', active: 9840, disabled: 730 },
]

export const exchangeActivity = [
  { day: 'Mon', active: 6420 },
  { day: 'Tue', active: 6810 },
  { day: 'Wed', active: 7120 },
  { day: 'Thu', active: 6980 },
  { day: 'Fri', active: 6240 },
  { day: 'Sat', active: 2180 },
  { day: 'Sun', active: 1640 },
  { day: 'Mon', active: 6580 },
  { day: 'Tue', active: 7040 },
  { day: 'Wed', active: 7260 },
  { day: 'Thu', active: 7180 },
  { day: 'Fri', active: 6420 },
  { day: 'Sat', active: 2360 },
  { day: 'Sun', active: 1720 },
]

export const oneDriveUsage = [
  { name: 'Used', value: 68, color: '#0F6CBD' },
  { name: 'Available', value: 32, color: '#D1D1D1' },
]

export const spark = (seed: number) =>
  Array.from({ length: 14 }, (_, i) => ({ i, v: 40 + Math.round(Math.sin(i * 0.7 + seed) * 14 + i * 1.6) }))
