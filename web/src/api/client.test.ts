import { afterEach, describe, expect, it, vi } from 'vitest'
import { AUTH_EXPIRED_EVENT, ApiError, VAULT_LOCKED_EVENT, apiGet, apiPost } from './client'

function stubWindowAndFetch(status: number, payload: unknown) {
  const events: string[] = []
  const dispatchEvent = vi.fn((ev: { type?: string }) => {
    if (ev?.type) events.push(ev.type)
    return true
  })
  vi.stubGlobal('window', {
    dispatchEvent,
    addEventListener: vi.fn(),
  })
  vi.stubGlobal('CustomEvent', class {
    type: string
    constructor(type: string) {
      this.type = type
    }
  })
  vi.stubGlobal('fetch', vi.fn(async () => new Response(
    payload === undefined ? null : JSON.stringify(payload),
    { status, headers: { 'Content-Type': 'application/json' } },
  )))
  return events
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('api client error and auth semantics', () => {
  it('dispatches AUTH_EXPIRED_EVENT only for UNAUTHORIZED / SESSION_INVALID on non-login endpoints', async () => {
    const events1 = stubWindowAndFetch(401, { error: { code: 'UNAUTHORIZED', message: 'Auth required' } })
    await expect(apiGet('/tenants')).rejects.toBeInstanceOf(ApiError)
    expect(events1).toContain(AUTH_EXPIRED_EVENT)

    const events2 = stubWindowAndFetch(401, { error: { code: 'INVALID_CREDENTIALS', message: 'Wrong password' } })
    await expect(apiPost('/auth/password', { currentPassword: 'bad', newPassword: '123' })).rejects.toBeInstanceOf(ApiError)
    expect(events2).not.toContain(AUTH_EXPIRED_EVENT)

    const events3 = stubWindowAndFetch(401, { error: { code: 'REAUTH_FAILED', message: 'Reauth failed' } })
    await expect(apiPost('/tenants/1/secret/reveal', { password: 'bad' })).rejects.toBeInstanceOf(ApiError)
    expect(events3).not.toContain(AUTH_EXPIRED_EVENT)

    const events4 = stubWindowAndFetch(401, { error: { code: 'TENANT_TOKEN_FAILED', message: 'Graph token failed' } })
    await expect(apiPost('/reports/scan', {})).rejects.toBeInstanceOf(ApiError)
    expect(events4).not.toContain(AUTH_EXPIRED_EVENT)
  })

  it('dispatches VAULT_LOCKED_EVENT on 423 or VAULT_LOCKED code', async () => {
    const events = stubWindowAndFetch(423, { error: { code: 'VAULT_LOCKED', message: 'Locked' } })
    await expect(apiGet('/tenants')).rejects.toBeInstanceOf(ApiError)
    expect(events).toContain(VAULT_LOCKED_EVENT)
  })
})
