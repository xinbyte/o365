import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react'
import { apiPost, IS_BACKEND } from '../api/client'
import { useData } from './data'
import { safeStorageGet, safeStorageSet } from './safe'
import type { Tenant } from '../types'

interface TenantContextValue {
  tenants: Tenant[]
  current: Tenant
  setCurrentId: (id: string) => void
  activateTenant: (id: string) => Promise<void>
}

const placeholder: Tenant = {
  id: 'none',
  name: 'No tenant',
  domain: 'Not connected',
  tenantId: '',
  health: 0,
  healthTone: 'critical',
  status: 'Expired',
  users: 0,
  admins: 0,
  licenseUsed: 0,
  licenseTotal: 0,
  domainsVerified: 0,
  domainsTotal: 0,
  secretDays: 0,
  lastSync: 'Unknown',
  tags: ['No tenant'],
  initials: 'NT',
  color: '#8A8886',
}

const TenantContext = createContext<TenantContextValue | null>(null)

export function TenantProvider({ children }: { children: ReactNode }) {
  const { tenants } = useData()
  const [currentId, setCurrentIdState] = useState(() => safeStorageGet('o365-tenant') ?? '')
  const setCurrentId = useCallback((id: string) => {
    setCurrentIdState(id)
    safeStorageSet('o365-tenant', id)
  }, [])
  const activateTenant = useCallback(async (id: string) => {
    if (IS_BACKEND) await apiPost(`/tenants/${id}/activate`)
    setCurrentId(id)
  }, [setCurrentId])
  const value = useMemo<TenantContextValue>(() => {
    const fallback = tenants.find((tenant) => tenant.selected) ?? tenants[0] ?? placeholder
    return {
      tenants,
      current: tenants.find((tenant) => tenant.id === currentId) ?? fallback,
      setCurrentId,
      activateTenant,
    }
  }, [currentId, tenants, setCurrentId, activateTenant])

  return <TenantContext.Provider value={value}>{children}</TenantContext.Provider>
}

export function useTenant() {
  const ctx = useContext(TenantContext)
  if (!ctx) throw new Error('useTenant must be used inside TenantProvider')
  return ctx
}
