import { describe, expect, it, vi } from 'vitest'
import { ApiError, getSystemInfo } from './client'

const sample = {
  application: 'somos-cuidadores-pv',
  version: '0.1.0',
  timezone: 'Europe/Madrid',
  serverTime: '2026-07-01T12:00:00+02:00',
}

describe('getSystemInfo', () => {
  it('devuelve los datos del servidor y llama al endpoint correcto', async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(sample), { status: 200 }))
    const info = await getSystemInfo('http://api.test', fetchMock as unknown as typeof fetch)
    expect(info).toEqual(sample)
    expect(fetchMock.mock.calls[0][0]).toBe('http://api.test/api/v1/system/ping')
  })

  it('lanza ApiError con el estado cuando el servidor responde con error', async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response('', { status: 503 }))
    await expect(getSystemInfo('', fetchMock as unknown as typeof fetch)).rejects.toMatchObject({
      name: 'ApiError',
      status: 503,
    })
  })

  it('lanza ApiError sin estado cuando no hay red', async () => {
    const fetchMock = vi.fn().mockRejectedValue(new TypeError('network'))
    const promise = getSystemInfo('', fetchMock as unknown as typeof fetch)
    await expect(promise).rejects.toBeInstanceOf(ApiError)
    await expect(promise).rejects.toMatchObject({ status: null })
  })
})
