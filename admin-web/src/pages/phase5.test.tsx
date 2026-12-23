import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { AgendaItem, Role, ServiceDetail, ServiceSummary, Worker } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, problem, session, user } from '../test/mockApi'

const page = <T,>(content: T[]) => ({ content, page: 0, size: 50, totalElements: content.length, totalPages: 1 })

function officeUser(role: Role = 'COORDINADOR') {
  return user(role, { permissions: ['SERVICIOS_GESTIONAR', 'CLIENTES_GESTIONAR', 'TRABAJADORES_GESTIONAR'] })
}

// 1 de diciembre de 2099: invierno (UTC+1) → 08:00Z son las 09:00 en Madrid
const summary: ServiceSummary = {
  id: 's1', start: '2099-12-01T08:00:00Z', end: '2099-12-01T10:00:00Z', status: 'PENDIENTE', typeName: 'Acompañamiento',
  careRecipientId: 'r1', recipientName: 'Dolores Pérez', clientName: 'Familia Pérez', address: 'Calle Luna 5, 28004 Madrid',
  workerId: null, workerName: null, openProposals: 0,
}

function detail(overrides: Partial<ServiceDetail> = {}): ServiceDetail {
  return {
    id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', phone: null, careNotes: null },
    serviceTypeId: 't1', typeName: 'Acompañamiento', date: '2099-12-01', startTime: '09:00:00', endTime: '11:00:00',
    start: summary.start, end: summary.end, overnight: false, durationMinutes: 120, address: summary.address,
    instructions: null, status: 'PENDIENTE', cancelReason: null, cancelledAt: null, version: 0, assignments: [], ...overrides,
  }
}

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

describe('servicios (oficina)', () => {
  it('lista los servicios agrupados por día con la hora de Madrid', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(officeUser())),
      'GET /api/v1/services': () => json(page([summary])),
    })
    renderAt('/panel/servicios?from=2099-12-01&to=2099-12-07')
    // Hora de Madrid y persona en la misma fila (columnas separadas)
    const row = await screen.findByRole('link', { name: /09:00–11:00\s*Dolores Pérez/ })
    expect(screen.getByRole('heading', { name: /, 1 de diciembre/i })).toBeInTheDocument()
    expect(row).toHaveTextContent('Sin asignar')
  })

  it('crea un servicio eligiendo la persona atendida y avisa si termina al día siguiente', async () => {
    let sent: Record<string, unknown> = {}
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(officeUser())),
      'GET /api/v1/services': () => json(page([])),
      'GET /api/v1/service-types': () => json([{ id: 't1', code: 'NOCHE', name: 'Acompañamiento nocturno', active: true }]),
      'GET /api/v1/care-recipients': () => json([{ id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', address: 'Calle Luna 5' }]),
      'POST /api/v1/services': (body) => {
        sent = body as Record<string, unknown>
        return json(detail({ overnight: true }), 201)
      },
      'GET /api/v1/services/s1': () => json(detail({ overnight: true })),
      'GET /api/v1/services/s1/history': () => json([]),
    })
    renderAt('/panel/servicios')
    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo servicio' }))
    const form = screen.getByRole('form', { name: 'Nuevo servicio' })
    await userEvent.click(within(form).getByRole('button', { name: 'Crear servicio' }))
    expect(await within(form).findByText('Elige la persona atendida')).toBeInTheDocument()

    await userEvent.type(within(form).getByLabelText('Persona atendida'), 'dolores')
    await userEvent.click(await within(form).findByRole('button', { name: /Dolores Pérez/ }))
    await userEvent.clear(within(form).getByLabelText('Día'))
    await userEvent.type(within(form).getByLabelText('Día'), '2099-12-01')
    // Todos los servicios son de fin abierto: no se pide hora de fin, solo una duración estimada
    expect(within(form).queryByLabelText('Hasta')).not.toBeInTheDocument()
    expect(within(form).queryByText('No se sabe a qué hora terminará')).not.toBeInTheDocument()
    await userEvent.clear(within(form).getByLabelText('Hora de recogida'))
    await userEvent.type(within(form).getByLabelText('Hora de recogida'), '22:00')
    await userEvent.selectOptions(within(form).getByLabelText('Duración estimada'), '600')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear servicio' }))

    expect(await screen.findByText('Servicio creado. Asígnalo o propónselo a trabajadores.')).toBeInTheDocument()
    expect(sent).toEqual({ careRecipientId: 'r1', serviceTypeId: 't1', date: '2099-12-01', startTime: '22:00', estimatedMinutes: 600 })
  })

  it('cancelar exige motivo y muestra el resultado', async () => {
    let reason = ''
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(officeUser())),
      'GET /api/v1/services/s1': () => json(detail()),
      'GET /api/v1/services/s1/history': () => json([{ occurredAt: '2099-11-01T10:00:00Z', actorLabel: 'ana@pv.test', action: 'SERVICIO_CREADO', changes: {} }]),
      'POST /api/v1/services/s1/cancel': (body) => {
        reason = (body as { reason: string }).reason
        return json(detail({ status: 'CANCELADO', cancelReason: reason, cancelledAt: '2099-11-02T10:00:00Z' }))
      },
    })
    renderAt('/panel/servicios/s1')
    expect(await screen.findByText('Servicio creado')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Cancelar servicio' }))
    const form = screen.getByRole('form', { name: 'Cancelar servicio' })
    await userEvent.click(within(form).getByRole('button', { name: 'Confirmar cancelación' }))
    expect(within(form).getByText('Indica el motivo de la cancelación')).toBeInTheDocument()
    await userEvent.type(within(form).getByLabelText('Motivo'), 'Ingreso hospitalario')
    await userEvent.click(within(form).getByRole('button', { name: 'Confirmar cancelación' }))
    expect(await screen.findByText('Servicio cancelado.')).toBeInTheDocument()
    expect(reason).toBe('Ingreso hospitalario')
    expect(screen.queryByRole('button', { name: 'Asignar a un trabajador' })).not.toBeInTheDocument()
  })

  it('para proponer solo se pueden elegir trabajadores con acceso y sin conflictos (los avisos no bloquean)', async () => {
    let sent: unknown
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(officeUser())),
      'GET /api/v1/services/s1': () => json(detail()),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/services/s1/candidates': () => json([
        { workerId: 'w1', fullName: 'Ana Con Acceso', phone: null, hasAccess: true, conflicts: [] },
        { workerId: 'w2', fullName: 'Berta Sin Acceso', phone: null, hasAccess: false, conflicts: [] },
        { workerId: 'w3', fullName: 'Carla Ocupada', phone: null, hasAccess: true, conflicts: [
          { kind: 'SERVICIO_SOLAPADO', blocking: true, message: 'Tiene otro servicio de 09:00 a 11:00 (Aseo, Luis).' }] },
        { workerId: 'w4', fullName: 'Dora Tardes', phone: null, hasAccess: true, conflicts: [
          { kind: 'FUERA_DE_DISPONIBILIDAD', blocking: false, message: 'Está fuera de su disponibilidad habitual de ese día.' }] },
      ]),
      'POST /api/v1/services/s1/offer': (body) => {
        sent = body
        return json(detail({ status: 'OFERTADO' }))
      },
    })
    renderAt('/panel/servicios/s1')
    await userEvent.click(await screen.findByRole('button', { name: 'Ofrecer a trabajadores concretos' }))
    const group = screen.getByRole('group', { name: 'Elegir trabajadores' })
    expect(await within(group).findByRole('checkbox', { name: /Berta Sin Acceso/ })).toBeDisabled()
    expect(within(group).getByRole('checkbox', { name: /Carla Ocupada/ })).toBeDisabled()
    expect(within(group).getByText('Tiene otro servicio de 09:00 a 11:00 (Aseo, Luis).')).toBeInTheDocument()
    expect(within(group).getByRole('checkbox', { name: /Dora Tardes/ })).toBeEnabled() // un aviso no bloquea
    expect(within(group).getByText(/Aviso: Está fuera de su disponibilidad/)).toBeInTheDocument()
    await userEvent.click(within(group).getByRole('checkbox', { name: /Ana Con Acceso/ }))
    await userEvent.click(within(group).getByRole('button', { name: 'Enviar propuesta' }))
    expect(await screen.findByText(/Propuesta enviada/)).toBeInTheDocument()
    expect(sent).toEqual({ workerIds: ['w1'] })
  })
})

describe('agenda del trabajador', () => {
  const me: Worker = {
    id: 'w1', fullName: 'Toni Trabajador', taxId: '12345678Z', email: null, phone: null, address: null, city: null,
    status: 'ACTIVO', hasAccess: true, createdAt: '2026-11-01T10:00:00Z', version: 0, qualifications: [], availability: [], absences: [],
  }
  const offer: AgendaItem = {
    serviceId: 's1', assignmentId: 'a1', start: summary.start, end: summary.end, typeName: 'Acompañamiento',
    recipientName: 'Dolores Pérez', address: 'Calle Luna 5', status: 'OFERTADO',
  }

  it('acepta una propuesta y, si otra persona se adelantó, lo explica', async () => {
    let first = true
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([]),
      'GET /api/v1/workers/me/offers': () => json([offer]),
      'POST /api/v1/workers/me/offers/a1/accept': () => {
        if (first) {
          first = false
          return problem(409, 'oferta-no-disponible', 'Esta propuesta ya no está disponible (otra persona la aceptó o la oficina la retiró).')
        }
        return json({ ...offer, careNotes: 'Hipertensión' })
      },
    })
    renderAt('/trabajador')
    const offers = await screen.findByRole('list', { name: 'Servicios disponibles' })
    expect(within(offers).getByText(/Dolores Pérez/)).toBeInTheDocument()
    await userEvent.click(within(offers).getByRole('button', { name: 'Aceptar' }))
    expect(await screen.findByText(/ya no está disponible/)).toBeInTheDocument()
  })

  it('muestra los servicios asignados con enlace al mapa y notas de cuidado', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([{ ...offer, phone: '600112233', instructions: 'Timbre 2ºB', careNotes: 'Hipertensión' }]),
      'GET /api/v1/workers/me/offers': () => json([]),
    })
    renderAt('/trabajador')
    const link = await screen.findByRole('link', { name: 'Calle Luna 5' })
    expect(link).toHaveAttribute('href', expect.stringContaining('google.com/maps'))
    expect(screen.getByText(/Hipertensión/)).toBeInTheDocument()
    // La hora y el tipo de servicio, en la tarjeta del servicio
    const card = screen.getByText('09:00–11:00').closest('li')
    expect(card).toHaveTextContent('Acompañamiento')
  })
})
