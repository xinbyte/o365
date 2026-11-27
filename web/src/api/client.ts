export const IS_BACKEND = import.meta.env.VITE_USE_MOCK !== 'true'
export const API_BASE = import.meta.env.VITE_API_BASE || '/api/v1'

export class ApiError extends Error {
  status: number
  code?: string
  constructor(status: number, message: string, code?: string) {
    super(message)
    this.status = status
    this.code = code
  }
}

export const STEP_UP_EVENT = 'o365:step-up-required'
export const STEP_UP_COMPLETED_EVENT = 'o365:step-up-completed'
export const STEP_UP_CANCELLED_EVENT = 'o365:step-up-cancelled'
export const AUTH_EXPIRED_EVENT = 'o365:auth-expired'
export const VAULT_LOCKED_EVENT = 'o365:vault-locked'

export interface ApiRequestOptions {
  signal?: AbortSignal
  allowStepUp?: boolean
}

interface StepUpWaiter {
  resolve: () => void
  reject: (error: ApiError) => void
}

const stepUpWaiters = new Set<StepUpWaiter>()

if (typeof window !== 'undefined') {
  window.addEventListener(STEP_UP_COMPLETED_EVENT, () => {
    for (const waiter of stepUpWaiters) waiter.resolve()
    stepUpWaiters.clear()
  })
  window.addEventListener(STEP_UP_CANCELLED_EVENT, () => {
    for (const waiter of stepUpWaiters) {
      waiter.reject(new ApiError(403, 'Re-authentication canceled', 'STEP_UP_CANCELLED'))
    }
    stepUpWaiters.clear()
  })
  window.addEventListener(AUTH_EXPIRED_EVENT, () => {
    for (const waiter of stepUpWaiters) {
      waiter.reject(new ApiError(401, 'Session expired', 'SESSION_INVALID'))
    }
    stepUpWaiters.clear()
  })
}

export function requestStepUp() {
  window.dispatchEvent(new CustomEvent(STEP_UP_EVENT))
}

function waitForStepUp(): Promise<void> {
  return new Promise((resolve, reject) => {
    stepUpWaiters.add({ resolve, reject })
    window.dispatchEvent(new CustomEvent(STEP_UP_EVENT))
  })
}

async function errorCode(response: Response): Promise<string | undefined> {
  try {
    const text = await response.clone().text()
    if (!text) return undefined
    return JSON.parse(text)?.error?.code
  } catch {
    return undefined
  }
}

function isAuthEndpoint(path: string): boolean {
  return path.startsWith('/auth/login')
    || path.startsWith('/auth/setup')
    || path.startsWith('/auth/step-up')
}

function isSessionExpiredCode(code?: string): boolean {
  return !code || code === 'UNAUTHORIZED' || code === 'SESSION_INVALID'
}

async function parseResponse<T>(path: string, response: Response): Promise<T> {
  if (response.status === 204) {
    return undefined as T
  }
  const text = await response.text()
  let body: { error?: { code?: string; message?: string } } | null = null
  try {
    body = text ? JSON.parse(text) : null
  } catch {
    body = null
  }
  if (!response.ok) {
    const code = body?.error?.code
    if (response.status === 401 && !isAuthEndpoint(path) && isSessionExpiredCode(code)) {
      window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
    }
    if (response.status === 423 || code === 'VAULT_LOCKED') {
      window.dispatchEvent(new CustomEvent(VAULT_LOCKED_EVENT))
    }
    throw new ApiError(response.status, body?.error?.message ?? response.statusText, code)
  }
  return (body ?? {}) as T
}

async function request<T>(path: string, init?: RequestInit, allowStepUp = true): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    credentials: 'include',
    ...init,
    headers: {
      Accept: 'application/json',
      ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
      ...(init?.headers ?? {}),
    },
  })
  if (allowStepUp && response.status === 403 && await errorCode(response) === 'STEP_UP_REQUIRED') {
    await waitForStepUp()
    return request<T>(path, init, false)
  }
  return parseResponse<T>(path, response)
}

export function apiGet<T>(path: string, options?: ApiRequestOptions) {
  return request<T>(path, { signal: options?.signal }, options?.allowStepUp ?? true)
}

export function apiPost<T>(path: string, body?: unknown, options?: ApiRequestOptions) {
  return request<T>(
    path,
    {
      method: 'POST',
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: options?.signal,
    },
    options?.allowStepUp ?? true,
  )
}

export function apiPatch<T>(path: string, body?: unknown, options?: ApiRequestOptions) {
  return request<T>(
    path,
    {
      method: 'PATCH',
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: options?.signal,
    },
    options?.allowStepUp ?? true,
  )
}

export function apiDelete<T>(path: string, options?: ApiRequestOptions) {
  return request<T>(path, { method: 'DELETE', signal: options?.signal }, options?.allowStepUp ?? true)
}

export async function apiUpload<T>(path: string, form: FormData, allowStepUp = true): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    method: 'POST',
    credentials: 'include',
    body: form,
    headers: { Accept: 'application/json' },
  })
  if (allowStepUp && response.status === 403 && await errorCode(response) === 'STEP_UP_REQUIRED') {
    await waitForStepUp()
    return apiUpload<T>(path, form, false)
  }
  return parseResponse<T>(path, response)
}
