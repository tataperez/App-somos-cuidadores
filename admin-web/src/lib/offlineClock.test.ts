import { beforeEach, describe, expect, it } from 'vitest'
import { ApiError } from '../api/client'
import { enqueueClock, flushClocks, pendingClocks, type PendingClock } from './offlineClock'

beforeEach(() => window.localStorage.clear())

describe('cola de fichajes sin conexión', () => {
  it('envía la entrada antes que la salida y vacía la cola', async () => {
    enqueueClock('u1', { serviceId: 's1', action: 'out', occurredAt: '2026-12-15T10:00:00.000Z' })
    enqueueClock('u1', { serviceId: 's1', action: 'in', occurredAt: '2026-12-15T09:00:00.000Z' })
    const order: string[] = []
    const r = await flushClocks('u1', async (p: PendingClock) => { order.push(p.action); return p.action })
    expect(order).toEqual(['in', 'out'])
    expect(r.sent).toHaveLength(2)
    expect(pendingClocks('u1')).toHaveLength(0)
  })

  it('se detiene si sigue sin conexión y conserva lo pendiente', async () => {
    enqueueClock('u1', { serviceId: 's1', action: 'in', occurredAt: '2026-12-15T09:00:00.000Z' })
    enqueueClock('u1', { serviceId: 's1', action: 'out', occurredAt: '2026-12-15T10:00:00.000Z' })
    const r = await flushClocks('u1', async () => { throw new ApiError('Sin conexión') })
    expect(r.remaining).toBe(2)
    expect(pendingClocks('u1')).toHaveLength(2)
  })

  it('descarta lo que el servidor rechaza (avisando) y da por hecho lo que ya estaba registrado', async () => {
    enqueueClock('u1', { serviceId: 's1', action: 'out', occurredAt: '2026-12-13T10:00:00.000Z' })
    enqueueClock('u1', { serviceId: 's2', action: 'out', occurredAt: '2026-12-15T10:00:00.000Z' })
    const r = await flushClocks('u1', async (p) => {
      if (p.serviceId === 's1') throw new ApiError('Tiene más de 48 horas.', 422, 'fichaje-sin-conexion-caducado')
      throw new ApiError('Ya fichaste la salida.', 422, 'salida-ya-fichada')
    })
    expect(r.rejected.map((x) => x.message)).toEqual(['Tiene más de 48 horas.'])
    expect(pendingClocks('u1')).toHaveLength(0)
  })

  it('cada persona tiene su propia cola en el mismo móvil', () => {
    enqueueClock('u1', { serviceId: 's1', action: 'in', occurredAt: '2026-12-15T09:00:00.000Z' })
    expect(pendingClocks('u2')).toHaveLength(0)
  })
})
