import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { ServiceDetail, ServiceSummary } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, problem, session, user } from '../test/mockApi'
import { mondayOf } from './services/WeekCalendar'

const office = () => user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR', 'CLIENTES_GESTIONAR', 'TRABAJADORES_GESTIONAR'] })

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

const summary = (id: string, startUtc: string, endUtc: string, extra: Partial<ServiceSummary> = {}): ServiceSummary => ({
  id, start: startUtc, end: endUtc, status: 'ASIGNADO', typeName: 'Acompañamiento', careRecipientId: 'r1',
  recipientName: 'Dolores Pérez', clientName: 'Familia', address: 'Calle Luna 5', workerId: 'w1', workerName: 'Ana',
  openProposals: 0, ...extra,
})

describe('calendario semanal', () => {
  it('calcula el lunes de cualquier día de la semana', () => {
    expect(mondayOf('2099-12-02')).toBe('2099-11-30') // miércoles → lunes
    expect(mondayOf('2099-12-06')).toBe('2099-11-30') // domingo → lunes anterior
    expect(mondayOf('2099-11-30')).toBe('2099-11-30')
  })

  it('coloca cada servicio en su día de Madrid (una noche aparece el día que empieza)', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/services': () => {
        return json({ content: [
          summary('a', '2099-12-01T08:00:00Z', '2099-12-01T10:00:00Z'),
          // 22:00 del jueves 3 en Madrid (21:00 UTC) a 08:00 del viernes
          summary('b', '2099-12-03T21:00:00Z', '2099-12-04T07:00:00Z', { recipientName: 'Noche Gómez', workerName: null, status: 'PENDIENTE' }),
        ], page: 0, size: 100, totalElements: 2, totalPages: 1 })
      },
    })
    renderAt('/panel/servicios?vista=semana&from=2099-12-02')
    const calendar = await screen.findByLabelText('Calendario semanal')
    const tuesday = within(calendar).getByRole('region', { name: /1 de diciembre/ })
    expect(within(tuesday).getByText('09:00–11:00')).toBeInTheDocument()
    const thursday = within(calendar).getByRole('region', { name: /3 de diciembre/ })
    expect(within(thursday).getByText('Noche Gómez')).toBeInTheDocument()
    expect(within(thursday).getByText('Sin asignar')).toBeInTheDocument()
    expect(within(calendar).getByRole('region', { name: /4 de diciembre/ })).toHaveTextContent('—')
    expect(screen.getByRole('button', { name: 'Semana' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('con más de 100 servicios en la semana, los muestra todos', async () => {
    let page = 0
    const { count } = mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/services': () => {
        const current = page++
        return json({ page: current, size: 100, totalElements: 101, totalPages: 2, content: current === 0
          ? Array.from({ length: 100 }, (_, i) => summary(`s${i}`, '2099-12-01T08:00:00Z', '2099-12-01T10:00:00Z'))
          : [summary('ultimo', '2099-12-06T08:00:00Z', '2099-12-06T10:00:00Z', { recipientName: 'Última del domingo' })] })
      },
    })
    renderAt('/panel/servicios?vista=semana&from=2099-12-02')
    const calendar = await screen.findByLabelText('Calendario semanal')
    expect(within(calendar).getByText('Última del domingo')).toBeInTheDocument()
    expect(within(calendar).getAllByRole('link')).toHaveLength(101)
    expect(count('GET /api/v1/services')).toBe(2)
  })
})

describe('conflictos', () => {
  it('la página de conflictos explica por qué el trabajador ya no puede hacer el servicio', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/services/conflicts': () => json([{ serviceId: 's1', start: '2099-12-01T08:00:00Z', end: '2099-12-01T10:00:00Z',
        typeName: 'Aseo', recipientName: 'Dolores Pérez', workerId: 'w1', workerName: 'Ana Ruiz',
        reasons: ['Está de ausencia (baja médica) del 1/12 al 3/12.'] }]),
    })
    renderAt('/panel/servicios/conflictos')
    const list = await screen.findByRole('list', { name: 'Conflictos' })
    expect(within(list).getByText('Ana Ruiz')).toBeInTheDocument()
    expect(within(list).getByText('Está de ausencia (baja médica) del 1/12 al 3/12.')).toBeInTheDocument()
    expect(within(list).getByRole('link', { name: /Dolores Pérez/ })).toHaveAttribute('href', '/panel/servicios/s1')
  })

  it('si al asignar hay un conflicto, se muestra el motivo devuelto por el servidor', async () => {
    const detail: ServiceDetail = {
      id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia', phone: null, careNotes: null },
      serviceTypeId: 't1', typeName: 'Aseo', date: '2099-12-01', startTime: '09:00:00', endTime: '11:00:00',
      start: '2099-12-01T08:00:00Z', end: '2099-12-01T10:00:00Z', overnight: false, durationMinutes: 120,
      address: 'Calle Luna 5', instructions: null, status: 'PENDIENTE', cancelReason: null, cancelledAt: null, version: 0,
      assignments: [],
    }
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/services/s1': () => json(detail),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/services/s1/candidates': () => json([{ workerId: 'w1', fullName: 'Ana Ruiz', phone: null, hasAccess: true, conflicts: [] }]),
      'POST /api/v1/services/s1/assign': () => problem(409, 'conflicto-agenda',
        'Ana Ruiz no puede hacer este servicio: Tiene otro servicio de 09:00 a 10:00 (Aseo, Luis).'),
    })
    renderAt('/panel/servicios/s1')
    await userEvent.click(await screen.findByRole('button', { name: 'Asignar a un trabajador' }))
    const group = screen.getByRole('group', { name: 'Elegir trabajador' })
    await userEvent.click(await within(group).findByRole('radio', { name: /Ana Ruiz/ }))
    await userEvent.click(within(group).getByRole('button', { name: 'Asignar' }))
    expect(await screen.findByText(/Ana Ruiz no puede hacer este servicio: Tiene otro servicio/)).toBeInTheDocument()
  })
})
