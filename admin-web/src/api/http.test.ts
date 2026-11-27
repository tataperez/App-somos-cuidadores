import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { json, mockApi, problem, session, user } from '../test/mockApi'
import { ApiError } from './client'
import { apiFetch, getAccessToken, setAccessToken, setSessionExpiredHandler } from './http'

beforeEach(() => setAccessToken('viejo'))
afterEach(() => {
  vi.unstubAllGlobals()
  setSessionExpiredHandler(null)
})

const authHeader = (init: RequestInit) => (init.headers as Record<string, string>).Authorization

describe('apiFetch', () => {
  it('envía el access token y devuelve el JSON', async () => {
    const api = mockApi({ 'GET /api/v1/users': () => json([{ id: 1 }]) })
    await expect(apiFetch('/api/v1/users')).resolves.toEqual([{ id: 1 }])
    expect(authHeader(api.calls[0].init)).toBe('Bearer viejo')
  })

  it('ante un 401 renueva la sesión una vez y repite la petición con el token nuevo', async () => {
    let n = 0
    const api = mockApi({
      'GET /api/v1/users': (_b, init) => (authHeader(init) === 'Bearer nuevo' ? json(['ok']) : problem(401, 'x', 'caducado')),
      'POST /api/v1/auth/refresh': () => { n++; return json(session(user('ADMINISTRADOR'), 'nuevo')) },
    })
    await expect(apiFetch('/api/v1/users')).resolves.toEqual(['ok'])
    expect(n).toBe(1)
    expect(getAccessToken()).toBe('nuevo')
    expect(api.calls.find((c) => c.key === 'POST /api/v1/auth/refresh')?.init.credentials).toBe('same-origin')
  })

  it('varias peticiones que reciben 401 a la vez comparten una sola renovación', async () => {
    const api = mockApi({
      'GET /api/v1/a': (_b, init) => (authHeader(init) === 'Bearer nuevo' ? json('a') : problem(401, 'x', 'x')),
      'GET /api/v1/b': (_b, init) => (authHeader(init) === 'Bearer nuevo' ? json('b') : problem(401, 'x', 'x')),
      'POST /api/v1/auth/refresh': async () => {
        await new Promise((r) => setTimeout(r, 10))
        return json(session(user('ADMINISTRADOR'), 'nuevo'))
      },
    })
    await expect(Promise.all([apiFetch('/api/v1/a'), apiFetch('/api/v1/b')])).resolves.toEqual(['a', 'b'])
    expect(api.count('POST /api/v1/auth/refresh')).toBe(1)
  })

  it('si la renovación falla, avisa de sesión caducada y lanza 401', async () => {
    mockApi({
      'GET /api/v1/users': () => problem(401, 'no-autenticado', 'Inicia sesión para continuar.'),
      'POST /api/v1/auth/refresh': () => problem(401, 'sesion-invalida', 'Tu sesión ha caducado.'),
    })
    const expired = vi.fn()
    setSessionExpiredHandler(expired)
    await expect(apiFetch('/api/v1/users')).rejects.toMatchObject({ status: 401, code: 'no-autenticado' })
    expect(expired).toHaveBeenCalledOnce()
    expect(getAccessToken()).toBeNull()
  })

  it('no intenta renovar en endpoints públicos (p. ej. login fallido)', async () => {
    const api = mockApi({ 'POST /api/v1/auth/login': () => problem(401, 'credenciales-invalidas', 'Correo o contraseña incorrectos') })
    await expect(apiFetch('/api/v1/auth/login', { method: 'POST', body: {}, auth: false }))
      .rejects.toMatchObject({ message: 'Correo o contraseña incorrectos' })
    expect(api.count('POST /api/v1/auth/refresh')).toBe(0)
  })

  it('traduce Problem Details: código, mensaje y errores por campo', async () => {
    mockApi({
      'POST /api/v1/users': () => problem(400, 'validacion', 'Revisa los datos marcados.', [
        { field: 'email', message: 'El correo es obligatorio' },
      ]),
    })
    const err = await apiFetch('/api/v1/users', { method: 'POST', body: {} }).catch((e: unknown) => e)
    expect(err).toBeInstanceOf(ApiError)
    expect(err).toMatchObject({ status: 400, code: 'validacion', fieldErrors: [{ field: 'email' }] })
  })

  it('sin red lanza un ApiError comprensible', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('network')))
    await expect(apiFetch('/api/v1/users')).rejects.toThrow('No se pudo conectar con el servidor')
  })
})
