import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { ServiceDetail } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'

const office = () => user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] })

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

const detail = (extra: Partial<ServiceDetail> = {}): ServiceDetail => ({
  id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', phone: null, careNotes: null },
  serviceTypeId: 't1', typeName: 'Acompañamiento', date: '2099-12-01', startTime: '10:00:00', endTime: '12:00:00',
  start: '2099-12-01T09:00:00Z', end: '2099-12-01T11:00:00Z', overnight: false, durationMinutes: 120,
  address: 'Calle Luna 5', instructions: null, status: 'PENDIENTE', cancelReason: null, cancelledAt: null, version: 0,
  assignments: [], ...extra,
})

const proposal = (id: string, name: string, extra = {}) => ({
  id, workerId: `w-${id}`, workerName: name, source: 'OFERTA' as const, status: 'PROPUESTA' as const,
  responseNote: null, respondedAt: null, createdAt: '2099-11-30T10:00:00Z', ...extra,
})

describe('servicios disponibles', () => {
  it('publica a todos los disponibles y lo muestra como «Disponible»', async () => {
    let published = false
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/services/s1': () => json(detail()),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
      'POST /api/v1/services/s1/publish': () => {
        published = true
        return json(detail({ status: 'OFERTADO', assignments: [proposal('a1', 'Ana'), proposal('a2', 'Beto')] }))
      },
    })
    renderAt('/panel/servicios/s1')
    // La primera prueba carga la página diferida: en máquinas lentas tarda más de 5 s
    await userEvent.click(await screen.findByRole('button', { name: 'Publicar a todos los disponibles' }, { timeout: 15_000 }))
    expect(await screen.findByText(/los trabajadores disponibles han recibido un aviso/)).toBeInTheDocument()
    expect(published).toBe(true)
    expect(screen.getByText(/Disponible: ofrecido a 2 trabajadores \(Ana, Beto\)/)).toBeInTheDocument()
    expect(screen.getAllByText('Disponible').length).toBeGreaterThan(0) // estado
  }, 60_000)

  it('la oficina ve quién aceptó el servicio, cuándo y el estado', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 1 }),
      'GET /api/v1/services/s1': () => json(detail({ status: 'ASIGNADO', assignments: [
        proposal('a1', 'Ana Cuidadora', { status: 'ACTIVA', respondedAt: '2099-11-30T09:05:00Z' }),
        proposal('a2', 'Beto', { status: 'RETIRADA' }),
      ] })),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
    })
    renderAt('/panel/servicios/s1')
    const who = await screen.findByLabelText('Trabajador asignado')
    expect(who).toHaveTextContent('Asignado a Ana Cuidadora: aceptó el servicio el 30/11/99, 10:05.')
    expect(screen.getAllByText('Asignado', { selector: 'span' }).length).toBeGreaterThan(0) // estado
    expect(screen.getByRole('link', { name: 'Avisos: 1 sin leer' })).toBeInTheDocument()
    // las retiradas quedan plegadas para que no tapen la ficha
    expect(within(screen.getByRole('list', { name: 'Asignaciones y propuestas' })).queryByText(/Beto/)).toBeNull()
    expect(screen.getByText('1 propuesta retirada')).toBeInTheDocument()
  })

  it('la página de avisos los marca como leídos y lleva al servicio', async () => {
    const reads: string[] = []
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: reads.length ? 0 : 1 }),
      'GET /api/v1/notifications/me': () => json([{ id: 'n1', kind: 'SERVICIO_ACEPTADO',
        title: 'Ana Cuidadora ha aceptado un servicio', body: 'Acompañamiento · Dolores Pérez · martes 1 de diciembre, 10:00–12:00.',
        link: '/panel/servicios/s1', serviceId: 's1', createdAt: '2099-11-30T09:05:00Z' }]),
      'POST /api/v1/notifications/me/n1/read': () => {
        reads.push('n1')
        return new Response(null, { status: 204 })
      },
      'GET /api/v1/services/s1': () => json(detail({ status: 'ASIGNADO' })),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
    })
    renderAt('/panel/avisos')
    const list = await screen.findByRole('list', { name: 'Avisos' })
    expect(within(list).getByText('Sin leer:', { exact: false })).toBeInTheDocument()
    await userEvent.click(within(list).getByRole('button', { name: /^Sin leer: Ana Cuidadora ha aceptado un servicio/ }))
    expect(await screen.findByRole('heading', { name: /Acompañamiento · Dolores Pérez/ })).toBeInTheDocument()
    expect(reads).toEqual(['n1'])
  })

  it('elimina un aviso y, tras confirmar, todos los leídos', async () => {
    const notice = (id: string, title: string, readAt?: string) => ({ id, kind: 'SERVICIO_ACEPTADO', title, body: 'Detalle.',
      createdAt: '2099-11-30T09:05:00Z', ...(readAt ? { readAt } : {}) })
    let items = [notice('n1', 'Uno'), notice('n2', 'Dos', '2099-11-30T10:00:00Z'), notice('n3', 'Tres')]
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(office())),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: items.filter((n) => !n.readAt).length }),
      'GET /api/v1/notifications/me': () => json(items),
      'DELETE /api/v1/notifications/me/n1': () => {
        items = items.filter((n) => n.id !== 'n1')
        return new Response(null, { status: 204 })
      },
      'DELETE /api/v1/notifications/me/read': () => {
        items = items.filter((n) => !n.readAt)
        return new Response(null, { status: 204 })
      },
    })
    renderAt('/panel/avisos')
    expect(await screen.findByRole('link', { name: 'Avisos: 2 sin leer' })).toBeInTheDocument()
    await userEvent.click(await screen.findByRole('button', { name: 'Eliminar aviso: Uno' }))
    await waitFor(() => expect(screen.queryByText('Uno')).not.toBeInTheDocument())
    expect(await screen.findByRole('link', { name: 'Avisos: 1 sin leer' })).toBeInTheDocument() // la campana, al momento

    await userEvent.click(screen.getByRole('button', { name: 'Eliminar leídos' }))
    expect(screen.getByText('Dos')).toBeInTheDocument() // aún sin confirmar
    await userEvent.click(screen.getByRole('button', { name: 'Sí, eliminar' }))
    await waitFor(() => expect(screen.queryByText('Dos')).not.toBeInTheDocument())
    expect(screen.getByText('Tres')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Eliminar leídos' })).not.toBeInTheDocument()
  })

  it('el trabajador ve «Servicios disponibles» y, al aceptar, la confirmación', async () => {
    const offer = { serviceId: 's1', assignmentId: 'a1', start: '2099-12-01T09:00:00Z', end: '2099-12-01T11:00:00Z',
      typeName: 'Acompañamiento', recipientName: 'Dolores Pérez', address: 'Calle Luna 5', status: 'OFERTADO' }
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 1 }),
      'GET /api/v1/workers/me': () => json({ id: 'w1', fullName: 'Toni', taxId: '12345678Z', email: null, phone: null, address: null,
        city: null, status: 'ACTIVO', hasAccess: true, createdAt: '2026-11-01T10:00:00Z', version: 0, qualifications: [], availability: [], absences: [] }),
      'GET /api/v1/workers/me/services': () => json([]),
      'GET /api/v1/workers/me/offers': () => json([offer]),
      'POST /api/v1/workers/me/offers/a1/accept': () => json({ ...offer, status: 'ASIGNADO' }),
    })
    renderAt('/trabajador')
    const offers = await screen.findByRole('list', { name: 'Servicios disponibles' })
    expect(screen.getByRole('heading', { name: 'Servicios disponibles (1)' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Avisos: 1 sin leer' })).toHaveAttribute('href', '/trabajador/avisos')
    await userEvent.click(within(offers).getByRole('button', { name: 'Aceptar' }))
    expect(await screen.findByText('Servicio aceptado: es tuyo y ya está en tu agenda.')).toBeInTheDocument()
  })
})
