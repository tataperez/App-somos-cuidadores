import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { CarePeriodDetail, CarePeriodSummary } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, problem, session, user } from '../test/mockApi'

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

const office = () => user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] })

const summary = (extra: Partial<CarePeriodSummary> = {}): CarePeriodSummary => ({
  id: 'p1', careRecipientId: 'r1', recipientName: 'Paciente Ingresado', clientName: 'Familia Hospital', workerId: 'w1',
  workerName: 'María', startDate: '2099-12-01', expectedEndDate: '2099-12-03', actualEndDate: null, shiftStart: '08:00:00',
  shiftEnd: '20:00:00', place: 'Hospital de Cruces, planta 4', status: 'ACTIVO', extensions: 0, endsTomorrow: false,
  pastExpectedEnd: false, ...extra,
})

const detail = (extra: Partial<CarePeriodSummary> = {}, version = 0): CarePeriodDetail => ({
  period: summary(extra), clientId: 'c1', serviceTypeId: 't1', typeName: 'Asistencia hospitalaria', notes: 'Habitación 412',
  version,
  days: ['2099-12-01', '2099-12-02', '2099-12-03'].map((day, i) => ({
    serviceId: `s${i}`, day, start: `${day}T07:00:00Z`, end: `${day}T19:00:00Z`, status: 'ASIGNADO' as const,
    workerId: 'w1', workerName: 'María', actualMinutes: null,
  })),
  events: [{ kind: 'ALTA', label: 'Periodo programado', at: '2099-11-20T10:00:00Z', newEnd: '2099-12-03', workerName: 'María', actorName: 'Carla Coord' }],
})

describe('asistencia hospitalaria por periodos', () => {
  it('lista los periodos y marca los que terminan mañana', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/care-periods': () => json([summary({ endsTomorrow: true }), summary({ id: 'p2', workerName: null, workerId: null })]),
    })
    renderAt('/panel/hospitalaria')
    const list = await screen.findByRole('list', { name: 'Periodos de asistencia' }, { timeout: 15_000 })
    expect(within(list).getByText('Termina mañana: decidir')).toBeInTheDocument()
    expect(within(list).getByText('sin trabajador')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Hospitalaria' })).toBeInTheDocument()
  }, 60_000)

  it('valida el alta antes de enviarla', async () => {
    const api = mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/care-periods': () => json([]),
    })
    renderAt('/panel/hospitalaria')
    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo periodo' }, { timeout: 15_000 }))
    const form = screen.getByRole('form', { name: 'Nuevo periodo' })
    await userEvent.clear(within(form).getByLabelText('Turno: hasta'))
    await userEvent.type(within(form).getByLabelText('Turno: hasta'), '08:00')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear periodo' }))
    expect(await within(form).findByText('Elige el paciente')).toBeInTheDocument()
    expect(within(form).getByText('El turno debe empezar y terminar a horas distintas')).toBeInTheDocument()
    expect(api.count('POST /api/v1/care-periods')).toBe(0)
  }, 60_000)

  it('prorroga con historial y avisa de la decisión pendiente', async () => {
    const sent: unknown[] = []
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/care-periods/p1': () => json(detail({ endsTomorrow: true })),
      'POST /api/v1/care-periods/p1/end-date': (body) => {
        sent.push(body)
        const d = detail({ expectedEndDate: '2099-12-10', extensions: 1 }, 1)
        d.events.push({ kind: 'PRORROGA', label: 'Prórroga', at: '2099-12-02T09:10:00Z', previousEnd: '2099-12-03',
          newEnd: '2099-12-10', note: 'Sigue ingresada', actorName: 'Carla Coord' })
        return json(d)
      },
    })
    renderAt('/panel/hospitalaria/p1')
    expect(await screen.findByText(/Mañana finaliza el periodo previsto de asistencia/, {}, { timeout: 15_000 })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Prorrogar' }))
    const form = screen.getByRole('form', { name: 'Prorrogar' })
    const date = within(form).getByLabelText('Prorrogar hasta')
    await userEvent.clear(date)
    await userEvent.type(date, '2099-12-10')
    await userEvent.type(within(form).getByLabelText('Nota (opcional)'), 'Sigue ingresada')
    await userEvent.click(within(form).getByRole('button', { name: 'Prorrogar' }))
    expect(await screen.findByText('Prorrogado hasta el 10/12/2099.')).toBeInTheDocument()
    expect(sent).toEqual([{ date: '2099-12-10', note: 'Sigue ingresada', version: 0 }])
    const history = screen.getByRole('list', { name: 'Historial del periodo' })
    expect(within(history).getByText(/del 03\/12\/2099 al 10\/12\/2099/)).toBeInTheDocument()
    expect(within(history).getByText('«Sigue ingresada»')).toBeInTheDocument()
  }, 60_000)

  it('si un día ya empezó, explica por qué no se puede finalizar antes', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/care-periods/p1': () => json(detail()),
      'POST /api/v1/care-periods/p1/finish': () =>
        problem(422, 'dia-iniciado', 'El día 02/12/2099 ya ha empezado o se ha realizado: el último día no puede ser anterior.'),
    })
    renderAt('/panel/hospitalaria/p1')
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar finalización' }, { timeout: 15_000 }))
    const form = screen.getByRole('form', { name: 'Confirmar finalización' })
    const date = within(form).getByLabelText('Último día de asistencia')
    await userEvent.clear(date)
    await userEvent.type(date, '2099-12-01')
    await userEvent.click(within(form).getByRole('button', { name: 'Confirmar finalización' }))
    expect(await screen.findByText(/ya ha empezado o se ha realizado/)).toBeInTheDocument()
  }, 60_000)
})
