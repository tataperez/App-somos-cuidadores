export interface SystemInfo {
  application: string
  version: string
  timezone: string
  serverTime: string
}

export class ApiError extends Error {
  readonly status: number | null

  constructor(message: string, status: number | null = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

export async function getSystemInfo(
  baseUrl: string,
  fetchImpl: typeof fetch = fetch,
): Promise<SystemInfo> {
  if (!baseUrl) {
    throw new ApiError('Falta configurar EXPO_PUBLIC_API_BASE_URL')
  }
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
