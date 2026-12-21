import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { SettlementDetail } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, problem, session, user } from '../test/mockApi'

const admin = () => user('ADMINISTRADOR', {
  permissions: ['USUARIOS_GESTIONAR', 'SERVICIOS_GESTIONAR', 'TARIFAS_GESTIONAR', 'LIQUIDACIONES_GESTIONAR'],
})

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

const line = (extra: Partial<SettlementDetail['lines'][number]> = {}): SettlementDetail['lines'][number] => ({
  id: 'l1', serviceId: 's1', serviceStart: '2026-12-01T08:00:00Z', label: 'Aseo · Dolores Pérez', minutes: 120,
  weekendMinutes: 0, weekendHourlyAmount: null, timeAmount: 24, nightMinutes: 0, holidayMinutes: 0, hourlyAmount: 12, perKmAmount: 0.25, nightPct: 0, holidayPct: 0,
  baseAmount: 24, supplementAmount: 0, km: 0, kmAmount: 0, total: 24, issues: [], ...extra,
})

const settlement = (extra: Partial<SettlementDetail> = {}): SettlementDetail => ({
  id: 'st1', party: 'TRABAJADOR', partyId: 'w1', partyName: 'Ana Cuidadora', periodFrom: '2026-12-01',
  periodTo: '2026-12-31', status: 'BORRADOR', linesTotal: 54.75, adjustmentsTotal: 0, total: 54.75,
  paidTotal: 0, outstanding: 54.75, createdAt: '2026-12-31T10:00:00Z', version: 0, payments: [],
  lines: [line(), line({ id: 'l2', serviceId: 's2', label: 'Compañía · Luis', minutes: 135, baseAmount: 27, timeAmount: 27, km: 15,
    kmAmount: 3.75, total: 30.75, issues: ['2 registros de km por revisar'] })],
  adjustments: [], ...extra,
})

describe('tarifas', () => {
  it('crea una tarifa de trabajador y muestra el error de solape del servidor', async () => {
    let sent: unknown
    let first = true
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/rates': () => json(first ? [] : [{ id: 'r1', party: 'TRABAJADOR', hourlyAmount: 12, perKmAmount: 0.25,
        nightPct: 25, holidayPct: 0, validFrom: '2026-01-01', version: 0 }]),
      'GET /api/v1/service-types': () => json([{ id: 't1', code: 'ASEO', name: 'Aseo', active: true }]),
      'GET /api/v1/workers': () => json({ content: [{ id: 'w1', fullName: 'Ana Cuidadora' }], page: 0, size: 100, totalElements: 1, totalPages: 1 }),
      'POST /api/v1/rates': (body) => {
        sent = body
        if (first) {
          first = false
          return problem(409, 'tarifa-solapada', 'Ya hay una tarifa con el mismo ámbito vigente en esas fechas.')
        }
        return json({ id: 'r1' }, 201)
      },
    })
    renderAt('/panel/tarifas')
    expect(await screen.findByText(/No hay tarifas/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Nueva tarifa' }))
    const form = screen.getByRole('form', { name: 'Nueva tarifa' })
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar tarifa' }))
    expect(within(form).getByText('Indica el precio por hora')).toBeInTheDocument()
    await userEvent.type(within(form).getByLabelText('Precio por hora de lunes a viernes (€)'), '12')
    const km = within(form).getByLabelText('Precio por km (€)')
    await userEvent.clear(km)
    await userEvent.type(km, '0,25')
    const night = within(form).getByLabelText('Suplemento nocturno (%)')
    await userEvent.clear(night)
    await userEvent.type(night, '25')
    const from = within(form).getByLabelText('Válida desde')
    await userEvent.clear(from)
    await userEvent.type(from, '2026-01-01')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar tarifa' }))
    expect(await within(form).findByText(/mismo ámbito vigente/)).toBeInTheDocument()
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar tarifa' }))
    expect(await screen.findByText('Tarifa creada.')).toBeInTheDocument()
    expect(sent).toEqual({ party: 'TRABAJADOR', hourlyAmount: 12, weekendHourlyAmount: null, perKmAmount: 0.25, nightPct: 25, holidayPct: 0,
      validFrom: '2026-01-01' })
    expect(screen.getByRole('list', { name: 'Lista de tarifas' })).toHaveTextContent('General · Todos los servicios')
    expect(screen.getByRole('list', { name: 'Lista de tarifas' })).toHaveTextContent('nocturno +25 %')
  })
})

describe('liquidaciones', () => {
  it('no deja aprobar con incidencias; tras recalcular, aprueba y añade ajustes con validación', async () => {
    let approvedWith: unknown
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/settlements/st1': () => json(settlement()),
      'POST /api/v1/settlements/st1/recalculate': () => json(settlement({ version: 1,
        lines: settlement().lines.map((l) => ({ ...l, issues: [] })) })),
      'POST /api/v1/settlements/st1/adjustments': (body) => json(settlement({ version: 2, adjustmentsTotal: -4.75,
        total: 50, lines: settlement().lines.map((l) => ({ ...l, issues: [] })),
        adjustments: [{ id: 'a1', amount: -4.75, reason: (body as { reason: string }).reason, createdAt: '2026-12-31T10:00:00Z' }] })),
      'POST /api/v1/settlements/st1/approve': (body) => {
        approvedWith = body
        return json(settlement({ status: 'APROBADA', version: 3, total: 50, approvedAt: '2026-12-31T11:00:00Z',
          lines: settlement().lines.map((l) => ({ ...l, issues: [] })) }))
      },
    })
    renderAt('/panel/liquidaciones/st1')
    expect(await screen.findByRole('heading', { name: 'Ana Cuidadora' })).toBeInTheDocument()
    expect(screen.getByText(/Un servicio tiene incidencias/)).toBeInTheDocument()
    expect(screen.getByText('⚠ 2 registros de km por revisar')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Aprobar' })).toBeDisabled()
    expect(screen.getByText('no es una nómina', { exact: false })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Recalcular' }))
    expect(await screen.findByText('Recalculada con las tarifas y km actuales.')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Añadir ajuste' }))
    const form = screen.getByRole('form', { name: 'Añadir ajuste' })
    await userEvent.type(within(form).getByLabelText('Importe (€)'), '0')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar ajuste' }))
    expect(within(form).getByText(/distinto de 0/)).toBeInTheDocument()
    expect(within(form).getByText('Indica el motivo')).toBeInTheDocument()
    await userEvent.clear(within(form).getByLabelText('Importe (€)'))
    await userEvent.type(within(form).getByLabelText('Importe (€)'), '-4,75')
    await userEvent.type(within(form).getByLabelText('Motivo'), 'Anticipo')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar ajuste' }))
    expect(await screen.findByRole('list', { name: 'Ajustes' })).toHaveTextContent('Anticipo')
    expect(screen.getByLabelText('Total')).toHaveTextContent('50,00 €')

    await userEvent.click(screen.getByRole('button', { name: 'Aprobar' }))
    expect(await screen.findByText('Aprobada: las cifras quedan fijadas.')).toBeInTheDocument()
    expect(approvedWith).toEqual({ version: 2 })
    expect(screen.getByRole('button', { name: 'Registrar pago' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Recalcular' })).not.toBeInTheDocument()
  })

  it('crea un borrador eligiendo trabajador y periodo, y explica si no hay servicios', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/settlements': () => json([]),
      'GET /api/v1/workers': () => json({ content: [{ id: 'w1', fullName: 'Ana Cuidadora' }], page: 0, size: 100, totalElements: 1, totalPages: 1 }),
      'POST /api/v1/settlements': () => problem(422, 'sin-servicios', 'No hay servicios realizados sin liquidar en ese periodo.'),
    })
    renderAt('/panel/liquidaciones')
    expect(await screen.findByText('No hay liquidaciones.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Nueva liquidación' }))
    const form = screen.getByRole('form', { name: 'Nueva liquidación' })
    await userEvent.click(within(form).getByRole('button', { name: 'Calcular borrador' }))
    expect(within(form).getByText('Elige el trabajador.')).toBeInTheDocument()
    await within(form).findByRole('option', { name: 'Ana Cuidadora' })
    await userEvent.selectOptions(within(form).getByLabelText('Trabajador'), 'w1')
    await userEvent.click(within(form).getByRole('button', { name: 'Calcular borrador' }))
    expect(await within(form).findByText(/No hay servicios realizados sin liquidar/)).toBeInTheDocument()
  })

  it('la coordinación no ve tarifas ni liquidaciones', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] }))),
      'GET /api/v1/services': () => json({ content: [], page: 0, size: 1, totalElements: 0, totalPages: 0 }),
      'GET /api/v1/services/conflicts': () => json([]),
      'GET /api/v1/mileage': () => json([]),
      'GET /api/v1/health': () => json({ status: 'UP' }),
      'GET /api/v1/system/info': () => json({}),
    })
    renderAt('/panel')
    const nav = await screen.findByRole('navigation', { name: 'Principal' })
    expect(within(nav).getByRole('link', { name: 'Kilómetros' })).toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Tarifas' })).not.toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Liquidaciones' })).not.toBeInTheDocument()
  })
})
