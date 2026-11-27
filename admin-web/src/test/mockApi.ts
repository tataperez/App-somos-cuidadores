import { vi } from 'vitest'
import type { Role, TokenResponse, User } from '../api/types'

type Handler = (body: unknown, init: RequestInit) => Response | Promise<Response>

export function json(data: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(data), { status, headers: { 'Content-Type': 'application/json', ...headers } })
}

export function problem(status: number, code: string, detail: string, errors?: unknown[]): Response {
  return json({ type: `urn:pv:problem:${code}`, status, detail, ...(errors ? { errors } : {}) }, status)
}

export function user(role: Role, overrides: Partial<User> = {}): User {
  const permissions: Record<Role, User['permissions']> = {
    ADMINISTRADOR: ['USUARIOS_GESTIONAR', 'CLIENTES_GESTIONAR', 'AGENDA_PROPIA'],
    COORDINADOR: ['CLIENTES_GESTIONAR', 'SERVICIOS_GESTIONAR'],
    TRABAJADOR: ['AGENDA_PROPIA'],
  }
  return {
    id: `id-${role}`,
    email: `${role.toLowerCase()}@pv.test`,
    fullName: { ADMINISTRADOR: 'Ana Admin', COORDINADOR: 'Carla Coord', TRABAJADOR: 'Toni Trabajador' }[role],
    role,
    status: 'ACTIVO',
    permissions: permissions[role],
    locked: false,
    lastLoginAt: null,
    createdAt: '2026-11-01T10:00:00Z',
    ...overrides,
  }
}

export function session(u: User, token = `token-${u.role}`): TokenResponse {
  return { accessToken: token, tokenType: 'Bearer', expiresAt: '2026-11-26T10:15:00Z', user: u }
}

/**
 * Sustituye fetch por un router de rutas "MÉTODO /ruta". Las rutas no definidas responden 404,
 * así un test falla de forma visible si la app llama a algo inesperado.
 */
export function mockApi(routes: Record<string, Handler>) {
  const calls: { key: string; init: RequestInit }[] = []
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = typeof input === 'string' ? input : input.toString()
    const key = `${init.method ?? 'GET'} ${new URL(url, 'http://localhost').pathname}`
    calls.push({ key, init })
    const handler = routes[key]
    if (!handler) return problem(404, 'no-mock', `Sin mock para ${key}`)
    const body = typeof init.body === 'string' ? JSON.parse(init.body) : undefined
    return handler(body, init)
  })
  vi.stubGlobal('fetch', fetchMock)
  return { calls, count: (key: string) => calls.filter((c) => c.key === key).length }
}
