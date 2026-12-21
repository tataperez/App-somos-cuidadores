import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { ControlReport } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'
import { hours } from './reports/ControlReportPanel'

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

const fig = (done: number, cancelled: number, minutes: number, km: number, billable?: number) => ({ done, cancelled, minutes, km, billable })

const report = (money: boolean): ControlReport => ({
  from: '2099-05-01', to: '2099-05-31', includesMoney: money,
  totals: fig(7, 1, 900, 12.5, money ? 270 : undefined), withoutRate: 0,
  categories: [{ key: 'CASA', name: 'Servicios de casas', figures: fig(6, 1, 840, 10, money ? 252 : undefined) },
    { key: 'TRASLADO', name: 'Traslados', figures: fig(1, 0, 60, 2.5, money ? 18 : undefined) }],
  clients: [{ key: 'c1', name: 'Familia Uno', figures: fig(2, 0, 240, 4, money ? 72 : undefined) }],
  workers: [{ key: 'w1', name: 'Ana', figures: fig(7, 1, 900, 12.5, money ? 270 : undefined) }],
  types: [{ key: 't1', name: 'Servicio de casa', figures: fig(6, 1, 840, 10) }],
  months: [{ key: '2099-05', name: '2099-05', figures: fig(7, 1, 900, 12.5) }],
  houses: {
    houses: 5, visits: 6, minutes: 840, km: 10,
    weeks: [{ weekStart: '2099-05-04', workerId: 'w1', workerName: 'Ana', houses: 5, visits: 5, minutes: 780, km: 8 },
      { weekStart: '2099-05-11', workerId: 'w1', workerName: 'Ana', houses: 1, visits: 1, minutes: 60, km: 2 }],
    byHouse: [{ recipientId: 'r1', recipientName: 'Persona Casa 1', address: 'Calle 1', clientName: 'Familia Uno', visits: 2, minutes: 240, workers: 1 }],
    visitList: [{ serviceId: 's1', start: '2099-05-04T07:00:00Z', actualStart: '2099-05-04T07:00:00Z', actualEnd: '2099-05-04T10:00:00Z',
      workerName: 'Ana', recipientName: 'Persona Casa 1', address: 'Calle 1', minutes: 180, km: 2 }],
    truncated: false,
  },
})

function api(role: 'ADMINISTRADOR' | 'COORDINADOR', money: boolean) {
  const calls: string[] = []
  const u = role === 'ADMINISTRADOR'
    ? user('ADMINISTRADOR', { permissions: ['SERVICIOS_GESTIONAR', 'LIQUIDACIONES_GESTIONAR'] })
    : user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] })
  const m = mockApi({
    'POST /api/v1/auth/refresh': () => json(session(u)),
    'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
    'GET /api/v1/clients': () => json({ content: [{ id: 'c1', fullName: 'Familia Uno' }], page: 0, size: 100, totalElements: 1, totalPages: 1 }),
    'GET /api/v1/workers': () => json({ content: [{ id: 'w1', fullName: 'Ana' }], page: 0, size: 100, totalElements: 1, totalPages: 1 }),
    'GET /api/v1/reports/control': () => json(report(money)),
  })
  return { calls, m }
}

describe('control mensual', () => {
  it('formatea las horas', () => {
    expect(hours(780)).toBe('13 h')
    expect(hours(150)).toBe('2 h 30 min')
    expect(hours(45)).toBe('45 min')
  })

  it('muestra operaciones, dinero, desgloses y el consolidado semanal de casas', async () => {
    const { m } = api('ADMINISTRADOR', true)
    renderAt('/panel/informes')
    expect(await screen.findByText('Servicios realizados', {}, { timeout: 15_000 })).toBeInTheDocument()
    expect(screen.getByText('Importe facturable')).toBeInTheDocument()
    const weekly = screen.getByRole('table', { name: 'Consolidado semanal' })
    expect(within(weekly).getAllByRole('row')[1]).toHaveTextContent('Ana5513 h')
    expect(screen.getByRole('table', { name: 'Horas por casa' })).toHaveTextContent('Persona Casa 1')
    expect(screen.getByRole('table', { name: 'Por grupo de servicio' })).toHaveTextContent('Traslados')
    // Filtrar por grupo vuelve a pedir el informe con el filtro
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Tipo de servicio' }), 'CASA')
    const last = m.calls.filter((c) => c.key === 'GET /api/v1/reports/control').length
    expect(last).toBeGreaterThanOrEqual(2)
  }, 60_000)

  it('la coordinación no ve importes', async () => {
    api('COORDINADOR', false)
    renderAt('/panel/informes')
    expect(await screen.findByText('Servicios realizados', {}, { timeout: 15_000 })).toBeInTheDocument()
    expect(screen.queryByText('Importe facturable')).not.toBeInTheDocument()
    expect(screen.queryByText('Facturable')).not.toBeInTheDocument()
  }, 60_000)
})
