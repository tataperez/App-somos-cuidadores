import { API_BASE_URL, ApiError, type FieldError } from './client'
import type { TokenResponse } from './types'

/**
 * Cliente HTTP de la aplicación.
 *
 * - El access token vive SOLO en memoria (nunca en localStorage): un XSS no puede robar una sesión duradera.
 * - El refresh token viaja en una cookie HttpOnly que el navegador envía a /api/v1/auth.
 * - Ante un 401, se renueva una sola vez (compartida entre peticiones simultáneas y, con Web Locks, entre
 *   pestañas) y se repite la petición. Si la renovación falla, se avisa a la app para volver al login.
 */

let accessToken: string | null = null
let refreshing: Promise<TokenResponse | null> | null = null
let onSessionExpired: (() => void) | null = null

export function setAccessToken(token: string | null) {
  accessToken = token
}

export function getAccessToken() {
  return accessToken
}

export function setSessionExpiredHandler(handler: (() => void) | null) {
  onSessionExpired = handler
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE'
  body?: unknown
  /** false para endpoints públicos (login, refresh, logout): no se intenta renovar ante un 401. */
  auth?: boolean
  accept?: string
}

export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await authorized(path, options)
  if (response.status === 204) {
    return undefined as T
  }
  return (await response.json()) as T
}

/** Descarga un archivo (p. ej. CSV) con la sesión actual. */
export async function apiDownload(path: string, accept: string): Promise<Blob> {
  return (await authorized(path, { accept })).blob()
}

async function authorized(path: string, options: RequestOptions): Promise<Response> {
  const { auth = true } = options
  let response = await send(path, options)
  if (response.status === 401 && auth) {
    const renewed = await refreshSession()
    if (!renewed) {
      onSessionExpired?.()
      throw await toApiError(response)
    }
    response = await send(path, options)
  }
  if (!response.ok) {
    throw await toApiError(response)
  }
  return response
}

async function send(path: string, { method = 'GET', body, auth = true, accept }: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = { Accept: accept ?? 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (auth && accessToken) headers.Authorization = `Bearer ${accessToken}`
  try {
    return await fetch(`${API_BASE_URL}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: 'same-origin',
    })
  } catch {
    throw new ApiError('No se pudo conectar con el servidor. Comprueba tu conexión.')
  }
}

/** Renueva la sesión con la cookie. Devuelve null si no hay sesión válida. Nunca lanza. */
export function refreshSession(): Promise<TokenResponse | null> {
  if (!refreshing) {
    refreshing = withCrossTabLock(doRefresh).finally(() => {
      refreshing = null
    })
  }
  return refreshing
}

async function doRefresh(): Promise<TokenResponse | null> {
  try {
    const r = await send('/api/v1/auth/refresh', { method: 'POST', auth: false })
    if (!r.ok) {
      setAccessToken(null)
      return null
    }
    const data = (await r.json()) as TokenResponse
    setAccessToken(data.accessToken)
    return data
  } catch {
    return null
  }
}

/** Serializa la renovación entre pestañas: la segunda espera y usa la cookie ya rotada por la primera. */
function withCrossTabLock<T>(fn: () => Promise<T>): Promise<T> {
  const locks = typeof navigator !== 'undefined' ? navigator.locks : undefined
  return locks ? locks.request('pv-refresh-session', fn) : fn()
}

async function toApiError(response: Response): Promise<ApiError> {
  let detail = `El servidor respondió con el estado ${response.status}`
  let code: string | null = null
  let fieldErrors: FieldError[] = []
  try {
    const p = (await response.json()) as { detail?: string; type?: string; errors?: FieldError[] }
    if (p.detail) detail = p.detail
    if (p.type?.startsWith('urn:pv:problem:')) code = p.type.slice('urn:pv:problem:'.length)
    if (Array.isArray(p.errors)) fieldErrors = p.errors
  } catch {
    // cuerpo vacío o no JSON: se mantiene el mensaje genérico
  }
  return new ApiError(detail, response.status, code, fieldErrors)
}
