import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { ActivityReport, Dashboard } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'

const admin = () => user('ADMINISTRADOR', { permissions: ['SERVICIOS_GESTIONAR', 'LIQUIDACIONES_GESTIONAR', 'TRABAJADORES_GESTIONAR'] })
const coordinator = () => user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR', 'CLIENTES_GESTIONAR'] })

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

const dashboard = (extra: Partial<Dashboard> = {}): Dashboard => ({
  date: '2027-06-14',
  today: { total: 4, unassigned: 1, assigned: 1, inProgress: 1, done: 1, cancelled: 1, notCheckedIn: 1 },
  upcoming: { unassigned: 2, openOffers: 1 },
  reviews: { kmPending: 3, absencesPending: 2, settlementsDraft: 1 },
  month: { done: 18, realMinutes: 1830, cancelled: 2, withCheckIn: 16, punctual: 12 },
  money: { receivable: 340.5, overdueCount: 1, overdueAmount: 120, incomeMonth: 1210.4 },
  load: Array.from({ length: 14 }, (_, i) => ({ day: `2027-06-${String(14 + i).padStart(2, '0')}`, assigned: i % 3, unassigned: i === 0 ? 1 : 0, done: i === 0 ? 1 : 0 })),
  ...extra,
})

const activity: ActivityReport = {
  from: '2027-05-01', to: '2027-05-31',
  totals: { scheduled: 4, done: 3, cancelled: 1, pending: 1, plannedMinutes: 300, realMinutes: 265, withCheckIn: 2, punctual: 1,
    avgDelayMinutes: 13, officeRecorded: 1, offersAccepted: 1, offersRejected: 1, avgAcceptMinutes: 30 },
  days: [{ day: '2027-05-10', scheduled: 4, done: 3, cancelled: 1, realMinutes: 265 }, { day: '2027-05-11', scheduled: 0, done: 0, cancelled: 0, realMinutes: 0 }],
  types: [{ typeName: 'Acompañamiento', done: 3, realMinutes: 265, cancelled: 1 }],
  workers: [{ workerId: 'w1', workerName: 'Ana Cuidadora', done: 2, realMinutes: 205, withCheckIn: 1, punctual: 1, avgDelayMinutes: 5, offersAccepted: 1, offersRejected: 0 }],
  clients: [{ clientId: 'c1', clientName: 'Familia X', done: 2, realMinutes: 205, cancelled: 0 }],
  cancelReasons: [{ reason: 'Hospitalización', count: 1 }],
}

describe('Fase 10 · panel e informes', () => {
  it('el inicio muestra hoy, lo pendiente, el mes, los cobros y la carga de los próximos días', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/dashboard': () => json(dashboard()),
      'GET /api/v1/services/conflicts': () => json([{ serviceId: 's9' }]),
    })
    renderAt('/panel')
    const today = await screen.findByRole('region', { name: /^Hoy, lunes, 14 de junio/ }, { timeout: 15_000 })
    expect(within(today).getByRole('link', { name: /4\s*Servicios/ })).toHaveTextContent('1 realizados · 1 en curso')
    expect(within(today).getByRole('link', { name: /Asignados sin fichar/ })).toHaveTextContent('1')
    const pending = screen.getByRole('region', { name: 'Por resolver' })
    expect(within(pending).getByRole('link', { name: /Conflictos de agenda/ })).toHaveAttribute('href', '/panel/servicios/conflictos')
    expect(within(pending).getByRole('link', { name: /Sin asignar \(7 días\)/ })).toHaveTextContent('1 ofrecidos esperando respuesta')
    expect(within(pending).getByRole('link', { name: /Km por revisar/ })).toHaveTextContent('3')
    expect(within(pending).getByRole('link', { name: /Ausencias por decidir/ })).toHaveTextContent('2')
    const month = screen.getByRole('region', { name: 'Este mes, hasta hoy' })
    expect(month).toHaveTextContent('30,5 h trabajadas')
    expect(within(month).getByRole('link', { name: /Puntualidad/ })).toHaveTextContent('75 %')
    expect(month).toHaveTextContent('1210,40 €') // en español, sin punto de miles con 4 cifras
    expect(screen.getByRole('region', { name: 'Cobros' })).toHaveTextContent('120,00 €Vencido (más de 30 días)1 cobros')
    // Gráfico con leyenda y la misma información en tabla
    const chart = screen.getByRole('region', { name: 'Carga de los próximos 14 días' })
    expect(within(chart).getByRole('list', { name: 'Leyenda' })).toHaveTextContent('RealizadosAsignadosSin asignar')
    expect(within(chart).getByRole('table')).toHaveTextContent('lunes, 14 de junio101') // realizados 1, asignados 0, sin asignar 1
  }, 60_000)

  it('la coordinación ve el inicio sin cifras económicas ni liquidaciones', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(coordinator())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/dashboard': () => json(dashboard({ money: null })),
      'GET /api/v1/services/conflicts': () => json([]),
    })
    renderAt('/panel')
    expect(await screen.findByRole('region', { name: 'Por resolver' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Cobros' })).not.toBeInTheDocument()
    expect(screen.queryByText('Liquidaciones en borrador')).not.toBeInTheDocument()
    expect(screen.queryByText('Ausencias por decidir')).not.toBeInTheDocument()
    expect(screen.queryByText('Conflictos de agenda')).not.toBeInTheDocument()
  })

  it('el informe de actividad: horas, puntualidad, propuestas y desglose', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(coordinator())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/reports/activity': () => json(activity),
    })
    renderAt('/panel/informes?vista=actividad')
    expect(await screen.findByRole('tab', { name: 'Actividad' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.queryByRole('tab', { name: 'Económico' })).not.toBeInTheDocument() // sin la pestaña «Económico»
    const summary = await screen.findByLabelText('Resumen de actividad')
    expect(summary).toHaveTextContent('Servicios programados43 realizados · 1 por realizar')
    expect(summary).toHaveTextContent('Horas trabajadas4,42 hPrevistas 5 h (−0,58 h)')
    expect(summary).toHaveTextContent('Puntualidad50 %1 de 2 entradas ≤ 10 min · retraso medio 13 min')
    expect(summary).toHaveTextContent('Se aceptan en 30 min de media')
    expect(screen.getByRole('table', { name: 'Actividad por trabajador' })).toHaveTextContent('Ana Cuidadora23,42100 % (1/1)5 min10')
    expect(screen.getByRole('table', { name: 'Motivos de cancelación' })).toHaveTextContent('Hospitalización1')
    expect(screen.getByRole('link', { name: 'Familia X' })).toHaveAttribute('href', '/panel/clientes/c1')
    expect(screen.getByRole('table', { name: 'Servicios por día' })).toHaveTextContent('lunes, 10 de mayo31')
  })

  it('la administración cambia a la pestaña «Económico»', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/reports/activity': () => json(activity),
      'GET /api/v1/reports/finance': () => json({
        from: '2027-05-01', to: '2027-05-31', truncated: false,
        totals: { services: 3, clientMinutes: 270, workerMinutes: 270, income: 120.78, timeIncome: 110.78, kmIncome: 10, cost: 57,
          margin: 63.78, clientKm: 20, workerKm: 20, collected: 0, paidOut: 0, receivable: 0, provisional: 3, withoutRate: 0 },
        months: [], workers: [], services: [],
      }),
    })
    renderAt('/panel/informes?vista=actividad')
    expect(await screen.findByLabelText('Resumen de actividad')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: 'Económico' }))
    expect(await screen.findByLabelText('Resumen del periodo')).toHaveTextContent('Ingresos (cobro a clientes)120,78 €')
    expect(screen.getByRole('tab', { name: 'Económico' })).toHaveAttribute('aria-selected', 'true')
  })
})
