export type HealthTone = 'healthy' | 'warning' | 'critical'
export type UserStatus = 'Enabled' | 'Disabled' | 'Pending' | 'Guest'

export interface Tenant {
  id: string
  name: string
  domain: string
  tenantId: string
  adminEmail?: string | null
  appId?: string
  hasSecret?: boolean
  selected?: boolean
  archived?: boolean
  archivedAt?: string | null
  health: number
  healthTone: HealthTone
  metricsAvailable?: boolean
  status: 'Active' | 'Suspended' | 'Expired'
  users: number
  admins: number
  licenseUsed: number
  licenseTotal: number
  licenseUsageSkuIds?: string[]
  domainsVerified: number
  domainsTotal: number
  secretDays: number
  secretKnown?: boolean
  secretEndDate?: string | null
  lastSync: string
  tags: string[]
  initials: string
  color: string
}

export interface User {
  id: string
  tenantId: string
  name: string
  upn: string
  status: UserStatus
  licenses: string[]
  licenseIds?: string[]
  licenseCodes?: string[]
  role: string
  location: string
  givenName?: string
  surname?: string
  jobTitle?: string
  department?: string
  officeLocation?: string
  mobilePhone?: string
  businessPhones?: string[]
  mail?: string
  preferredLanguage?: string
  city?: string
  state?: string
  country?: string
  postalCode?: string
  streetAddress?: string
  companyName?: string
  employeeId?: string
  employeeType?: string
  userType?: string
  lastSignIn: string
  created: string
  initials: string
  color: string
  warnings?: string[]
}

export interface UsageTopItem {
  name: string
  upn?: string
  url?: string
  owner?: string
  ownerUpn?: string
  lastActivity: string
  itemCount?: number
  activeItemCount?: number
  storageBytes: number
  allocatedBytes?: number
}

export interface UsageSummary {
  available: boolean
  type: string
  refreshedAt?: string
  accounts?: number
  sites?: number
  reports?: number
  active?: number
  inactive?: number
  itemCount?: number
  activeItemCount?: number
  storageBytes?: number
  storageAllocatedBytes?: number
  top?: UsageTopItem[]
  error?: string
  code?: string
}

export interface TenantUsage {
  scope?: 'tenant'
  mailbox: UsageSummary
  oneDrive: UsageSummary
  sharePoint: UsageSummary
}

export interface PortfolioUsage {
  scope: 'portfolio'
  tenants: number
  mailbox: UsageSummary
  oneDrive: UsageSummary
  sharePoint: UsageSummary
}

export interface PlatformUser {
  seqNo: number
  username: string
  role: 'ADMIN' | 'OPERATOR' | 'VIEWER'
  enabled: boolean
}

export interface V1ImportRow {
  line: number
  tenantId: string
  appId: string
  userId: string
  remarks: string
  status: 'ready' | 'duplicate' | 'invalid'
  message: string
}

export interface V1ImportPreview {
  source: string
  encoding: string
  totalRows: number
  ready: number
  duplicate: number
  invalid: number
  details: V1ImportRow[]
  detailsTruncated: boolean
}

export interface V1ImportResult {
  totalRows: number
  created: number
  skipped: number
  invalid: number
  selectedTenantId: string | null
}

export interface PrivilegedUser {
  id: string
  roleName: string
  userPrincipalName: string
  displayName: string
  accountEnabled: boolean
  usageLocation: string
  initials: string
  color: string
}

export interface NotificationItem {
  id: string
  severity: 'critical' | 'warning' | 'info'
  title: string
  detail: string
  tenantId: string
  tenant: string
  time: string
  href: string
  read: boolean
}

export interface Alert {
  id: string
  severity: 'critical' | 'warning' | 'info'
  title: string
  tenant: string
  detail: string
  time: string
}

export interface AuditEvent {
  id: string
  tenantId?: string
  actor: string
  action: string
  target: string
  tenant: string
  detail?: string
  createdAt?: string | number
  time: string
  result: 'success' | 'failed'
}

export interface LicenseSku {
  id: string
  skuId?: string
  name: string
  code?: string
  skuPartNumber?: string
  total: number
  assigned: number
  available?: number
  status: 'Enabled' | 'Warning' | 'Suspended'
}

export interface DomainRecord {
  id: string
  domain: string
  tenant: string
  status: 'Verified' | 'Pending' | 'Unverified' | 'Deleting'
  type: 'Default' | 'Custom'
  dns: string
  cloudflare: boolean
}

export interface AppCredential {
  keyId: string
  displayName: string
  endDateTime: string
}

export interface AppRegistration {
  id: string
  objectId?: string
  name: string
  tenant: string
  appId: string
  secretDays: number
  secretKnown?: boolean
  secretEndDate?: string | null
  secretCount?: number
  credentials?: AppCredential[]
  permissions: number
  grantedPermissions?: number
  permissionsKnown?: boolean
  permissionCheckError?: string
  missing?: number
  lastValidated?: string | null
  configuredApp?: boolean
}

export interface SettingItem {
  key: string
  value: string
  configured: boolean
  sensitive: boolean
  decode: string
}

export interface SettingsData {
  items: SettingItem[]
  integrations: {
    cloudflareConfigured: boolean
    wechatConfigured: boolean
    wechatEnabled: boolean
    graphTenants: number
    reportEnabled: boolean
  }
}

export interface ReportRun {
  seqNo: number
  tenantId: string
  appId: string
  remarks: string
  rptDt: string | number
  totalUser: string
  totalGlobalAdmin: string
  enableGlobalAdmin: string
  disableGlobalAdmin: string
  spo: string
  status: string
  runType: string
}

export interface Invitation {
  id: string
  code: string
  tenant?: string
  licenses: string
  status: 'Active' | 'In progress' | 'Used' | 'Expired' | 'Revoked' | 'Error'
  validUntil: string | number | null
  startDt?: string | number | null
  suffix?: string
  seqNo?: number
  result?: string
  link?: string
}

export interface Job {
  id: string
  type: string
  tenantId: string
  status: 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'PARTIAL' | 'FAILED' | 'CANCELLED'
  progress: number
  total: number
  succeeded: number
  failed: number
  result?: string
  error?: string
  createdAt?: string | number
  startedAt?: string | number
  finishedAt?: string | number
}
