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
export const AUTH_EXPIRED_EVENT = 'o365:auth-expired'

export function requestStepUp() {
  window.dispatchEvent(new CustomEvent(STEP_UP_EVENT))
}

async function parseResponse<T>(response: Response): Promise<T> {
  const text = await response.text()
  let body: { error?: { code?: string; message?: string } } | null = null
  try {
    body = text ? JSON.parse(text) : null
  } catch {
    body = null
  }
  if (!response.ok) {
    const code = body?.error?.code
    if (response.status === 403 && code === 'STEP_UP_REQUIRED') {
      window.dispatchEvent(new CustomEvent(STEP_UP_EVENT))
    }
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent(AUTH_EXPIRED_EVENT))
    }
    throw new ApiError(response.status, body?.error?.message ?? response.statusText, code)
  }
  return body as T
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    credentials: 'include',
    ...init,
    headers: {
      Accept: 'application/json',
      ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
      ...(init?.headers ?? {}),
    },
  })
  return parseResponse<T>(response)
}

export function apiGet<T>(path: string) {
  return request<T>(path)
}

export function apiPost<T>(path: string, body?: unknown) {
  return request<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })
}

export function apiPatch<T>(path: string, body?: unknown) {
  return request<T>(path, { method: 'PATCH', body: body === undefined ? undefined : JSON.stringify(body) })
}

export function apiDelete<T>(path: string) {
  return request<T>(path, { method: 'DELETE' })
}

export async function apiUpload<T>(path: string, form: FormData): Promise<T> {
  const response = await fetch(`${API_BASE}${path}`, {
    method: 'POST',
    credentials: 'include',
    body: form,
    headers: { Accept: 'application/json' },
  })
  return parseResponse<T>(response)
}
