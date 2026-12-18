import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { WorkerSettlement } from '../api/records'
import type { SettlementLine } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'

const admin = () => user('ADMINISTRADOR', { permissions: ['SERVICIOS_GESTIONAR', 'LIQUIDACIONES_GESTIONAR'] })

function renderAt(path: string) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </AuthProvider>,
  )
}

beforeEach(() => setAccessToken(null))
afterEach(() => vi.unstubAllGlobals())

/** Viernes 22:00 → sábado 02:00, 5 km: 2 h × 10 € + 2 h × 15 € + 20 % nocturno + 5 km × 0,30 €. */
const line: SettlementLine = {
  id: 'l1', serviceId: 's1', serviceStart: '2027-04-23T20:00:00Z', label: 'Acompañamiento · Dolores Pérez',
  minutes: 240, weekendMinutes: 120, nightMinutes: 240, holidayMinutes: 0, hourlyAmount: 10, weekendHourlyAmount: 15,
  perKmAmount: 0.3, nightPct: 20, holidayPct: 0, baseAmount: 50, supplementAmount: 10, timeAmount: 60, km: 5,
  kmAmount: 1.5, total: 61.5, issues: [],
}

const base: WorkerSettlement = {
  serviceId: 's1', completed: true, state: 'PENDIENTE', perService: false, workerName: 'Lucía Gómez', line,
  calculatedAmount: 61.5, manual: false, changes: [], payments: [],
}

const service = {
  id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', phone: null, careNotes: null },
  serviceTypeId: 't1', typeName: 'Acompañamiento', date: '2027-04-23', startTime: '22:00:00', endTime: '02:00:00',
  start: '2027-04-23T20:00:00Z', end: '2027-04-24T00:00:00Z', overnight: true, durationMinutes: 240,
  address: 'Calle Luna 5', instructions: null, status: 'REALIZADO', cancelReason: null, cancelledAt: null, version: 3,
  assignments: [], execution: { actualStart: '2027-04-23T20:00:00Z', actualEnd: '2027-04-24T00:00:00Z', actualMinutes: 240, differenceMinutes: 0, source: 'OFICINA', version: 0 },
}

describe('liquidación del trabajador', () => {
  it('calcula, modifica con motivo conservando el original, confirma y marca como pagada', async () => {
    let current: WorkerSettlement = base
    const sent: Record<string, unknown> = {}
    mockApi({
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/services/s1': () => json(service),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
      'GET /api/v1/billing/services/s1': () => json({ serviceId: 's1', completed: false }),
      'GET /api/v1/services/s1/worker-settlement': () => json(current),
      'POST /api/v1/services/s1/worker-settlement/calculate': () => {
        current = { ...base, state: 'CALCULADA', perService: true, settlementId: 'st1', version: 0, finalAmount: 61.5, difference: 0 }
        return json(current)
      },
      'PUT /api/v1/services/s1/worker-settlement/final-amount': (body) => {
        sent.final = body
        current = { ...current, finalAmount: 70, difference: 8.5, manual: true, version: 1,
          changes: [{ amount: 8.5, reason: 'Noche complicada', by: 'Jefa (jefa@pv.test)', at: '2027-04-25T08:00:00Z' }] }
        return json(current)
      },
      'POST /api/v1/services/s1/worker-settlement/confirm': (body) => {
        sent.confirm = body
        current = { ...current, state: 'CONFIRMADA', version: 2, outstanding: 70, paid: 0, approvedAt: '2027-04-25T09:00:00Z' }
        return json(current)
      },
      'POST /api/v1/services/s1/worker-settlement/pay': (body) => {
        sent.pay = body
        current = { ...current, state: 'PAGADA', version: 3, outstanding: 0, paid: 70,
          payments: [{ id: 'p1', amount: 70, paidOn: '2027-04-25', method: 'TRANSFERENCIA', reference: 'Nómina abril', createdAt: '2027-04-25T10:00:00Z' }] }
        return json(current)
      },
    })
    renderAt('/panel/servicios/s1')
    const section = await screen.findByRole('region', { name: 'Liquidación del trabajador' }, { timeout: 15_000 })
    expect(section).toHaveTextContent('Pendiente de liquidación')
    expect(section).toHaveTextContent('4 h · 2 h fin de semana/festivo · 4 h nocturnas')
    expect(section).toHaveTextContent('Suplemento nocturno10,00 € (20 % de 22:00 a 06:00)')
    expect(section).toHaveTextContent('5 km × 0,30 € = 1,50 €')
    expect(section).toHaveTextContent('Total calculado61,50 €')

    await userEvent.click(within(section).getByRole('button', { name: 'Calcular automáticamente' }))
    expect(await within(section).findByText('Calculada')).toBeInTheDocument()

    await userEvent.click(within(section).getByRole('button', { name: 'Modificar importe' }))
    const form = within(section).getByRole('form', { name: 'Importe manual' })
    await userEvent.clear(within(form).getByLabelText('Importe final a pagar (€)'))
    await userEvent.type(within(form).getByLabelText('Importe final a pagar (€)'), '70')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar importe' }))
    expect(within(form).getByText('Indica el motivo')).toBeInTheDocument()
    await userEvent.type(within(form).getByLabelText('Motivo u observaciones'), 'Noche complicada')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar importe' }))
    expect(await within(section).findByText(/\+8,50 € \(modificación manual\)/)).toBeInTheDocument()
    expect(sent.final).toEqual({ amount: 70, reason: 'Noche complicada' })
    expect(within(section).getByLabelText('Modificaciones del importe')).toHaveTextContent('Noche complicada · por Jefa (jefa@pv.test)')
    expect(section).toHaveTextContent('Importe calculado61,50 €')

    await userEvent.click(within(section).getByRole('button', { name: 'Confirmar liquidación' }))
    expect(await within(section).findByText('Confirmada (pendiente de pago)')).toBeInTheDocument()
    expect(sent.confirm).toEqual({ version: 1 })

    await userEvent.click(within(section).getByRole('button', { name: 'Marcar como pagada' }))
    const pay = within(section).getByRole('form', { name: 'Registrar pago' })
    await userEvent.type(within(pay).getByLabelText('Referencia (opcional)'), 'Nómina abril')
    await userEvent.click(within(pay).getByRole('button', { name: 'Marcar como pagada' }))
    expect(await within(section).findByText('Pagada')).toBeInTheDocument()
    expect(sent.pay).toMatchObject({ version: 2, method: 'TRANSFERENCIA', reference: 'Nómina abril' })
    expect(within(section).getByLabelText('Pagos')).toHaveTextContent('Nómina abril')
  }, 60_000)

  it('si el servicio va en una liquidación por periodo, se gestiona desde ella', async () => {
    mockApi({
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/services/s1': () => json(service),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
      'GET /api/v1/billing/services/s1': () => json({ serviceId: 's1', completed: false }),
      'GET /api/v1/services/s1/worker-settlement': () => json({ ...base, state: 'CONFIRMADA', settlementId: 'st9', version: 4, finalAmount: 61.5 }),
    })
    renderAt('/panel/servicios/s1')
    const section = await screen.findByRole('region', { name: 'Liquidación del trabajador' }, { timeout: 15_000 })
    expect(section).toHaveTextContent('dentro de una liquidación por periodo')
    expect(within(section).queryByRole('button', { name: 'Marcar como pagada' })).not.toBeInTheDocument()
    expect(within(section).getByRole('link', { name: 'Ver liquidación' })).toHaveAttribute('href', '/panel/liquidaciones/st9')
  }, 60_000)
})
