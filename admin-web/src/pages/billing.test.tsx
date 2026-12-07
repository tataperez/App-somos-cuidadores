import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { SettlementDetail, SettlementLine } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'

const admin = () => user('ADMINISTRADOR', { permissions: ['SERVICIOS_GESTIONAR', 'LIQUIDACIONES_GESTIONAR', 'TARIFAS_GESTIONAR'] })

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

/** Martes, acompañamiento al médico de 2 h y 10 km (ejemplo de la especificación). */
const line = (extra: Partial<SettlementLine> = {}): SettlementLine => ({
  id: 'l1', serviceId: 's1', serviceStart: '2026-12-01T09:00:00Z', label: 'Acompañamiento · Dolores Pérez',
  minutes: 120, weekendMinutes: 0, nightMinutes: 0, holidayMinutes: 0, hourlyAmount: 24.2, weekendHourlyAmount: 31.19,
  perKmAmount: 0.5, nightPct: 0, holidayPct: 0, baseAmount: 48.4, supplementAmount: 0, timeAmount: 48.4, km: 10,
  kmAmount: 5, total: 53.4, issues: [], ...extra,
})

const common = {
  'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
}

describe('facturación por horas y km', () => {
  it('la ficha de un servicio realizado muestra el cálculo para el cliente, el trabajador y la rentabilidad', async () => {
    mockApi({
      ...common,
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/services/s1': () => json({
        id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', phone: null, careNotes: null },
        serviceTypeId: 't1', typeName: 'Acompañamiento', date: '2026-12-01', startTime: '10:00:00', endTime: '12:00:00',
        start: '2026-12-01T09:00:00Z', end: '2026-12-01T11:00:00Z', overnight: false, durationMinutes: 120,
        address: 'Calle Luna 5', instructions: null, status: 'REALIZADO', cancelReason: null, cancelledAt: null, version: 3,
        assignments: [], execution: { actualStart: '2026-12-01T09:00:00Z', actualEnd: '2026-12-01T11:00:00Z', actualMinutes: 120, differenceMinutes: 0, source: 'OFICINA', version: 0 },
      }),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
      'GET /api/v1/billing/services/s1': () => json({
        serviceId: 's1', completed: true, margin: 26.9,
        client: { settled: false, line: line() },
        worker: { settled: true, settlementId: 'st9', settlementStatus: 'APROBADA',
          line: line({ hourlyAmount: 12, weekendHourlyAmount: 14, perKmAmount: 0.25, timeAmount: 24, kmAmount: 2.5, total: 26.5 }) },
      }),
    })
    renderAt('/panel/servicios/s1')
    const client = await screen.findByRole('group', { name: 'Cobro al cliente' }, { timeout: 15_000 })
    expect(client).toHaveTextContent('Provisional: aún no liquidado')
    expect(client).toHaveTextContent('2 h × 24,20 €')
    expect(client).toHaveTextContent('Coste del tiempo48,40 €')
    expect(client).toHaveTextContent('10 km × 0,50 €')
    expect(client).toHaveTextContent('Coste del desplazamiento5,00 €')
    expect(client).toHaveTextContent('Total53,40 €')
    const worker = screen.getByRole('group', { name: 'Pago al trabajador' })
    expect(worker).toHaveTextContent('(aprobada)')
    expect(within(worker).getByRole('link', { name: 'liquidación' })).toHaveAttribute('href', '/panel/liquidaciones/st9')
    expect(worker).toHaveTextContent('Total26,50 €')
    expect(screen.getByLabelText('Rentabilidad del servicio')).toHaveTextContent('26,90 € (50,4 % de lo cobrado)')
  }, 60_000)

  it('una línea de fin de semana muestra cada tramo con su precio', async () => {
    const st: SettlementDetail = {
      id: 'st1', party: 'CLIENTE', partyId: 'c1', partyName: 'Familia Pérez', periodFrom: '2026-12-01', periodTo: '2026-12-31',
      status: 'APROBADA', linesTotal: 55.39, adjustmentsTotal: 0, total: 55.39, paidTotal: 0, outstanding: 55.39,
      createdAt: '2026-12-31T10:00:00Z', approvedAt: '2026-12-31T10:00:00Z', version: 1, adjustments: [], payments: [],
      lines: [line({ minutes: 120, weekendMinutes: 60, km: 0, kmAmount: 0, timeAmount: 55.39, total: 55.39 })],
    }
    const paid: unknown[] = []
    mockApi({
      ...common,
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/settlements/st1': () => json(st),
      'POST /api/v1/settlements/st1/payments': (body) => {
        paid.push(body)
        return json({ ...st, version: 2, paidTotal: 20, outstanding: 35.39,
          payments: [{ id: 'p1', amount: 20, paidOn: '2026-12-31', method: 'BIZUM', reference: 'Primer pago', createdAt: '2026-12-31T11:00:00Z' }] })
      },
    })
    renderAt('/panel/liquidaciones/st1')
    const table = await screen.findByRole('table', { name: 'Servicios liquidados' })
    expect(table).toHaveTextContent('1 h × 24,20 € + 1 h × 31,19 € (fin de semana/festivo)')

    // Cobro parcial con validación de lo pendiente
    await userEvent.click(screen.getByRole('button', { name: 'Registrar cobro' }))
    const form = screen.getByRole('form', { name: 'Registrar cobro' })
    await userEvent.clear(within(form).getByLabelText('Importe (€)'))
    await userEvent.type(within(form).getByLabelText('Importe (€)'), '60')
    await userEvent.click(within(form).getByRole('button', { name: 'Registrar cobro' }))
    expect(within(form).getByText('No puede superar lo pendiente (55,39 €)')).toBeInTheDocument()
    await userEvent.clear(within(form).getByLabelText('Importe (€)'))
    await userEvent.type(within(form).getByLabelText('Importe (€)'), '20')
    await userEvent.selectOptions(within(form).getByLabelText('Forma de pago'), 'BIZUM')
    await userEvent.type(within(form).getByLabelText('Referencia (opcional)'), 'Primer pago')
    await userEvent.click(within(form).getByRole('button', { name: 'Registrar cobro' }))
    expect(await screen.findByText('Cobro registrado.')).toBeInTheDocument()
    expect(paid).toEqual([expect.objectContaining({ amount: 20, method: 'BIZUM', reference: 'Primer pago', version: 1 })])
    expect(screen.getByLabelText('Pagos')).toHaveTextContent('Cobrado: 20,00 € · Pendiente: 35,39 €')
    expect(screen.getByRole('list', { name: 'Cobros recibidos' })).toHaveTextContent('Bizum · Primer pago')
  })

  it('cuentas por cobrar con el total pendiente', async () => {
    mockApi({
      ...common,
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/settlements/receivables': () => json([
        { settlementId: 'st1', partyId: 'c1', partyName: 'Familia Pérez', periodFrom: '2026-11-01', periodTo: '2026-11-30',
          total: 120.78, paid: 50, outstanding: 70.78, approvedAt: '2026-12-01T10:00:00Z' },
        { settlementId: 'st2', partyId: 'c2', partyName: 'Familia Gómez', periodFrom: '2026-11-01', periodTo: '2026-11-30',
          total: 53.4, paid: 0, outstanding: 53.4, approvedAt: '2026-12-02T10:00:00Z' },
      ]),
    })
    renderAt('/panel/cobros')
    expect(await screen.findByLabelText('Total pendiente')).toHaveTextContent('124,18 €')
    const table = screen.getByRole('table', { name: 'Cuentas por cobrar' })
    expect(within(table).getByRole('link', { name: 'Familia Pérez' })).toHaveAttribute('href', '/panel/liquidaciones/st1')
    expect(table).toHaveTextContent('70,78 €')
  })

  it('el informe muestra ingresos, coste, rentabilidad y km', async () => {
    mockApi({
      ...common,
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/reports/finance': () => json({
        from: '2026-12-01', to: '2026-12-31', truncated: false,
        totals: { services: 2, clientMinutes: 240, workerMinutes: 240, income: 120.78, timeIncome: 110.78, kmIncome: 10, cost: 57,
          margin: 63.78, clientKm: 20, workerKm: 20, collected: 50, paidOut: 0, receivable: 70.78, provisional: 1, withoutRate: 0 },
        months: [{ month: '2026-12', services: 2, clientMinutes: 240, income: 120.78, cost: 57, margin: 63.78, clientKm: 20, collected: 50 }],
        workers: [{ workerId: 'w1', workerName: 'Ana Cuidadora', services: 2, workerMinutes: 240, income: 120.78, cost: 57, margin: 63.78, workerKm: 20 }],
        services: [{ serviceId: 's1', start: '2026-12-01T09:00:00Z', typeName: 'Acompañamiento', recipientName: 'Dolores Pérez',
          clientName: 'Familia Pérez', workerName: 'Ana Cuidadora', clientMinutes: 120, clientKm: 10, income: 53.4, cost: 26.5, margin: 26.9, provisional: true }],
      }),
    })
    renderAt('/panel/informes?vista=economico')
    const summary = await screen.findByLabelText('Resumen del periodo')
    expect(summary).toHaveTextContent('Ingresos (cobro a clientes)120,78 €')
    expect(summary).toHaveTextContent('Tiempo 110,78 € · km 10,00 €')
    expect(summary).toHaveTextContent('Rentabilidad63,78 €52,8 %')
    expect(summary).toHaveTextContent('Km cobrados a clientes20 km')
    expect(summary).toHaveTextContent('Pendiente de cobro hoy70,78 €')
    expect(screen.getByRole('table', { name: 'Rentabilidad por trabajador' })).toHaveTextContent('Ana Cuidadora')
    expect(screen.getByRole('table', { name: 'Rentabilidad por servicio' })).toHaveTextContent('26,90 € · provisional')
    expect(screen.getByRole('table', { name: 'Ingresos por mes' })).toHaveTextContent('diciembre de 2026')
  })

  it('la tarifa admite un precio por hora para sábados, domingos y festivos', async () => {
    const created: unknown[] = []
    mockApi({
      ...common,
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/rates': () => json([]),
      'GET /api/v1/service-types': () => json([]),
      'GET /api/v1/clients': () => json({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 }),
      'POST /api/v1/rates': (body) => {
        created.push(body)
        return json({ id: 'r1' }, 201)
      },
    })
    renderAt('/panel/tarifas')
    await userEvent.click(await screen.findByRole('button', { name: /Nueva tarifa/ }))
    const form = screen.getByRole('form', { name: 'Nueva tarifa' })
    await userEvent.type(within(form).getByLabelText('Precio por hora de lunes a viernes (€)'), '24,20')
    await userEvent.type(within(form).getByLabelText('Precio por hora sábados, domingos y festivos (€)'), '31,19')
    await userEvent.clear(within(form).getByLabelText('Precio por km (€)'))
    await userEvent.type(within(form).getByLabelText('Precio por km (€)'), '0,50')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar tarifa' }))
    expect(await screen.findByText('Tarifa creada.')).toBeInTheDocument()
    expect(created).toEqual([expect.objectContaining({ hourlyAmount: 24.2, weekendHourlyAmount: 31.19, perKmAmount: 0.5 })])
  })
})
