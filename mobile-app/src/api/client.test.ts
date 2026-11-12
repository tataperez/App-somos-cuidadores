import { ApiError, getSystemInfo } from './client'

const sample = {
  application: 'somos-cuidadores-pv',
  version: '0.1.0',
  timezone: 'Europe/Madrid',
  serverTime: '2026-07-01T12:00:00+02:00',
}

const asFetch = (fn: unknown) => fn as typeof fetch

describe('getSystemInfo', () => {
  it('devuelve los datos del servidor y llama al endpoint correcto', async () => {
    const fetchMock = jest.fn().mockResolvedValue({ ok: true, status: 200, json: async () => sample })
    const info = await getSystemInfo('http://api.test', asFetch(fetchMock))
    expect(info).toEqual(sample)
    expect(fetchMock.mock.calls[0][0]).toBe('http://api.test/api/v1/system/ping')
  })

  it('falla con ApiError si falta la URL base', async () => {
    await expect(getSystemInfo('')).rejects.toBeInstanceOf(ApiError)
  })

  it('falla con el estado HTTP cuando el servidor responde con error', async () => {
    const fetchMock = jest.fn().mockResolvedValue({ ok: false, status: 503 })
    await expect(getSystemInfo('http://api.test', asFetch(fetchMock))).rejects.toMatchObject({
      status: 503,
    })
  })

  it('falla sin estado cuando no hay red', async () => {
    const fetchMock = jest.fn().mockRejectedValue(new TypeError('network'))
    await expect(getSystemInfo('http://api.test', asFetch(fetchMock))).rejects.toMatchObject({
      status: null,
    })
  })
})
