import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { AgendaItem, ServiceDetail, TransferReminder } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { soundPrefs } from '../lib/sound'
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

beforeEach(() => {
  setAccessToken(null)
  localStorage.clear()
})
afterEach(() => vi.unstubAllGlobals())

const office = () => user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] })
const me = {
  id: 'w1', fullName: 'Toni', taxId: '12345678Z', email: null, phone: null, address: null, city: null, status: 'ACTIVO',
  hasAccess: true, createdAt: '2026-11-01T10:00:00Z', version: 0, qualifications: [], availability: [], absences: [],
}
const transfer: AgendaItem = {
  serviceId: 's1', assignmentId: 'a1', start: '2099-12-01T07:30:00Z', end: '2099-12-01T09:30:00Z', typeName: 'Traslado',
  recipientName: 'Dolores Pérez', address: 'Calle Luna 5', status: 'ASIGNADO', category: 'TRASLADO',
  destination: 'Hospital de Cruces',
}

describe('el trabajador no puede realizar un servicio aceptado', () => {
  it('lo devuelve con un motivo obligatorio y sale de su agenda', async () => {
    const sent: unknown[] = []
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json(sent.length ? [] : [transfer]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'POST /api/v1/workers/me/services/s1/give-up': (body) => {
        sent.push(body)
        return new Response(null, { status: 204 })
      },
    })
    renderAt('/trabajador')
    const agenda = await screen.findByRole('list', { name: /Servicios del/ }, { timeout: 15_000 })
    // El traslado muestra el destino
    expect(within(agenda).getByText('Hospital de Cruces')).toBeInTheDocument()
    await userEvent.click(within(agenda).getByRole('button', { name: 'No puedo realizar este servicio' }))
    const form = screen.getByRole('form', { name: 'No puedo realizar este servicio' })
    await userEvent.type(within(form).getByLabelText('Motivo'), 'no')
    await userEvent.click(within(form).getByRole('button', { name: 'Avisar a la oficina' }))
    expect(await within(form).findByText('Explica brevemente el motivo (al menos 5 caracteres)')).toBeInTheDocument()
    expect(sent).toHaveLength(0)

    await userEvent.clear(within(form).getByLabelText('Motivo'))
    await userEvent.type(within(form).getByLabelText('Motivo'), 'Tengo cita médica a esa hora')
    await userEvent.click(within(form).getByRole('button', { name: 'Avisar a la oficina' }))
    expect(await screen.findByText(/Hemos avisado a la oficina de que no puedes realizar el servicio/)).toBeInTheDocument()
    expect(sent).toEqual([{ reason: 'Tengo cita médica a esa hora' }])
    expect(screen.queryByText('Hospital de Cruces')).not.toBeInTheDocument()
  }, 60_000)

  it('si ya lo ha empezado, el servidor lo impide y se explica', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([transfer]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'POST /api/v1/workers/me/services/s1/give-up': () =>
        problem(422, 'servicio-iniciado', 'El servicio ya se ha iniciado: avisa a la oficina.'),
    })
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'No puedo realizar este servicio' }, { timeout: 15_000 }))
    await userEvent.type(screen.getByLabelText('Motivo'), 'Me he puesto enferma')
    await userEvent.click(screen.getByRole('button', { name: 'Avisar a la oficina' }))
    expect(await screen.findByText('El servicio ya se ha iniciado: avisa a la oficina.')).toBeInTheDocument()
  }, 60_000)

  it('un servicio con el desplazamiento iniciado no ofrece devolverlo', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([{ ...transfer, travelStartedAt: '2099-12-01T06:50:00Z' }]),
      'GET /api/v1/workers/me/offers': () => json([]),
    })
    renderAt('/trabajador')
    await screen.findByRole('list', { name: /Servicios del/ }, { timeout: 15_000 })
    expect(screen.queryByRole('button', { name: 'No puedo realizar este servicio' })).not.toBeInTheDocument()
  }, 60_000)
})

describe('la oficina', () => {
  const detail = (extra: Partial<ServiceDetail> = {}): ServiceDetail => ({
    id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', phone: null, careNotes: null },
    serviceTypeId: 't1', typeName: 'Traslado', typeCategory: 'TRASLADO', date: '2099-12-01', startTime: '08:30:00',
    endTime: '10:30:00', start: '2099-12-01T07:30:00Z', end: '2099-12-01T09:30:00Z', overnight: false, durationMinutes: 120,
    address: 'Calle Luna 5', instructions: null, destination: 'Hospital de Cruces', status: 'PENDIENTE', cancelReason: null,
    cancelledAt: null, version: 1,
    assignments: [{ id: 'a1', workerId: 'w1', workerName: 'Ana', source: 'OFERTA', status: 'DESISTIDA',
      responseNote: 'Tengo cita médica', respondedAt: '2099-11-30T10:00:00Z', createdAt: '2099-11-29T10:00:00Z' }],
    ...extra,
  })

  it('ve quién dejó el servicio y por qué, y el destino del traslado', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/services/s1': () => json(detail()),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
    })
    renderAt('/panel/servicios/s1')
    expect(await screen.findByText('Hospital de Cruces', {}, { timeout: 15_000 })).toBeInTheDocument()
    expect(screen.getByText('Recogida')).toBeInTheDocument()
    expect(screen.getByText(/motivo: «Tengo cita médica»/)).toBeInTheDocument()
    expect(screen.getByText('Cancelada por el trabajador')).toBeInTheDocument()
  }, 60_000)

  it('ve el estado de los recordatorios de los traslados', async () => {
    const r = (extra: Partial<TransferReminder>): TransferReminder => ({
      serviceId: 's1', start: '2099-12-01T07:30:00Z', typeName: 'Traslado', recipientName: 'Dolores Pérez',
      clientName: 'Familia Pérez', address: 'Calle Luna 5', destination: 'Hospital de Cruces', workerId: 'w1',
      workerName: 'Ana', status: 'PROGRAMADO', sendAt: '2099-11-30T17:00:00Z', sentAt: null, ...extra,
    })
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/reminders/transfers': () => json([
        r({}),
        r({ serviceId: 's2', status: 'SIN_TRABAJADOR', workerId: null, workerName: null, destination: null }),
        r({ serviceId: 's3', status: 'ENVIADO', sentAt: '2099-11-30T17:05:00Z' }),
      ]),
    })
    renderAt('/panel/servicios/recordatorios')
    const list = await screen.findByRole('list', { name: 'Recordatorios de traslados' }, { timeout: 15_000 })
    expect(within(list).getByText('Se enviará')).toBeInTheDocument()
    expect(within(list).getByText('Sin trabajador asignado')).toBeInTheDocument()
    expect(within(list).getByText('Recordatorio enviado')).toBeInTheDocument()
    expect(within(list).getByText('sin indicar')).toBeInTheDocument()
    expect(within(list).getAllByText('Destino: Hospital de Cruces')).toHaveLength(2)
  }, 60_000)
})

describe('avisos en la app', () => {
  it('cada aviso muestra su tipo', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 1 }),
      'GET /api/v1/notifications/me': () => json([
        { id: 'n1', kind: 'SERVICIO_MODIFICADO', title: 'Cambio de horario', body: 'Antes: 09:00', createdAt: '2099-11-30T10:00:00Z' },
        { id: 'n2', kind: 'SERVICIO_RECORDATORIO', title: 'Recordatorio de traslado: mañana', body: 'Destino: Hospital',
          createdAt: '2099-11-30T17:00:00Z', readAt: '2099-11-30T18:00:00Z' },
      ]),
    })
    renderAt('/trabajador/avisos')
    const list = await screen.findByRole('list', { name: 'Avisos' }, { timeout: 15_000 })
    expect(within(list).getByText('Modificación')).toBeInTheDocument()
    expect(within(list).getByText('Recordatorio')).toBeInTheDocument()
  }, 60_000)

  it('el sonido se puede apagar y elegir, y los avisos no van por correo', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/notifications/me/preferences': () => json({ emailEnabled: true, pushEnabled: true, email: null,
        accountEmail: 'trabajador@pv.test', emailAvailable: true, pushAvailable: true, devices: 0 }),
    })
    renderAt('/trabajador/cuenta')
    const group = await screen.findByRole('group', { name: 'Sonido de los avisos' }, { timeout: 15_000 })
    expect(screen.getByText(/No se\s+envían por correo/)).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: 'Avisos por correo' })).not.toBeInTheDocument()
    const box = within(group).getByRole('checkbox', { name: 'Sonar al llegar un aviso nuevo' })
    expect(box).toBeChecked()
    await userEvent.selectOptions(within(group).getByRole('combobox', { name: 'Tono' }), 'doble')
    expect(soundPrefs()).toEqual({ enabled: true, tone: 'doble' })
    await userEvent.click(box)
    expect(soundPrefs()).toEqual({ enabled: false, tone: 'doble' })
    expect(within(group).getByRole('button', { name: 'Probar sonido' })).toBeDisabled()
  }, 60_000)
})
