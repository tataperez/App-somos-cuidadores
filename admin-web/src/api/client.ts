export interface SystemInfo {
  application: string
  version: string
  timezone: string
  serverTime: string
}

export interface FieldError {
  field: string
  message: string
}

/**
 * Error de la API. `code` es el identificador estable del Problem Details del backend
 * (`urn:pv:problem:<code>`) y `message` el texto pensado para mostrarse al usuario.
 */
export class ApiError extends Error {
  readonly status: number | null
  readonly code: string | null
  readonly fieldErrors: FieldError[]

  constructor(message: string, status: number | null = null, code: string | null = null, fieldErrors: FieldError[] = []) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }
}

/** Base de la API: vacía = mismo origen (proxy de Vite en desarrollo, nginx en producción). */
export const API_BASE_URL: string = (import.meta.env?.VITE_API_BASE_URL ?? '').replace(/\/$/, '')

export async function getSystemInfo(
  baseUrl: string = API_BASE_URL,
  fetchImpl: typeof fetch = fetch,
): Promise<SystemInfo> {
  let response: Response
  try {
    response = await fetchImpl(`${baseUrl}/api/v1/system/ping`, {
      headers: { Accept: 'application/json' },
    })
  } catch {
    throw new ApiError('No se pudo conectar con el servidor')
  }
  if (!response.ok) {
    throw new ApiError(`El servidor respondió con el estado ${response.status}`, response.status)
  }
  return (await response.json()) as SystemInfo
}
