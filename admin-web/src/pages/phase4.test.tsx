import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { Client, Role, Worker } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, problem, session, user } from '../test/mockApi'

const emptyPage = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }

function client(overrides: Partial<Client> = {}): Client {
  return {
    id: 'c1', fullName: 'Lola Martín', taxId: null, email: null, phone: '600112233', billingAddress: 'Calle Sol 3',
    notes: null, status: 'ACTIVO', createdAt: '2026-11-26T10:00:00Z', version: 0, recipients: [], ...overrides,
  }
}

function worker(overrides: Partial<Worker> = {}): Worker {
  return {
    id: 'w1', fullName: 'Pedro Gil', taxId: '12345678Z', email: 'pedro@pv.test', phone: null, address: null,
    city: null, notes: null, status: 'ACTIVO', hasAccess: false, createdAt: '2026-11-26T10:00:00Z', version: 0,
    qualifications: [], availability: [], absences: [], ...overrides,
  }
}

function withPermissions(role: Role) {
  const perms: Record<Role, ReturnType<typeof user>['permissions']> = {
    ADMINISTRADOR: ['USUARIOS_GESTIONAR', 'CLIENTES_GESTIONAR', 'TRABAJADORES_GESTIONAR', 'AGENDA_PROPIA'],
    COORDINADOR: ['CLIENTES_GESTIONAR', 'TRABAJADORES_GESTIONAR', 'SERVICIOS_GESTIONAR', 'CALENDARIO_VER_TODO'],
    TRABAJADOR: ['AGENDA_PROPIA'],
  }
  return user(role, { permissions: perms[role] })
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

describe('clientes', () => {
  it('coordinación ve Clientes, Trabajadores y Ausencias, pero no Usuarios', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('COORDINADOR'))),
      'GET /api/v1/clients': () => json(emptyPage),
    })
    renderAt('/panel/clientes')
    expect(await screen.findByText('Todavía no hay clientes. Crea el primero.')).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: 'Principal' })
    for (const name of ['Clientes', 'Trabajadores', 'Ausencias']) {
      expect(within(nav).getByRole('link', { name })).toBeInTheDocument()
    }
    expect(within(nav).queryByRole('link', { name: 'Usuarios' })).not.toBeInTheDocument()
  })

  it('una respuesta lenta de la lista no sobrescribe los resultados de la búsqueda', async () => {
    const summary = (id: string, fullName: string) => ({ id, fullName, taxId: null, email: null, phone: null,
      status: 'ACTIVO' as const, activeRecipients: 1 })
    const pageOf = (...items: ReturnType<typeof summary>[]) => ({ ...emptyPage, content: items, totalElements: items.length,
      totalPages: 1 })
    let calls = 0
    let releaseFirst: () => void = () => undefined
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('COORDINADOR'))),
      'GET /api/v1/clients': () => {
        calls++
        // La lista inicial (sin filtrar) tarda; la búsqueda responde enseguida
        if (calls === 1) return new Promise<Response>((r) => { releaseFirst = () => r(json(pageOf(summary('c9', 'Familia Antigua')))) })
        return json(pageOf(summary('c1', 'Inés Muñoz')))
      },
    })
    renderAt('/panel/clientes')
    await userEvent.type(await screen.findByRole('searchbox', { name: 'Buscar' }), 'rosario')
    expect(await screen.findByText('Inés Muñoz')).toBeInTheDocument()
    releaseFirst()
    await new Promise((r) => setTimeout(r, 50))
    expect(screen.getByText('Inés Muñoz')).toBeInTheDocument()
    expect(screen.queryByText('Familia Antigua')).not.toBeInTheDocument()
  })

  it('crea un cliente, abre su ficha y muestra el NIF duplicado junto al campo', async () => {
    let attempt = 0
    let sent: Record<string, unknown> = {}
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('ADMINISTRADOR'))),
      'GET /api/v1/clients': () => json(emptyPage),
      'POST /api/v1/clients': (body) => {
        sent = body as Record<string, unknown>
        return ++attempt === 1
          ? problem(409, 'nif-duplicado', 'Ya existe un cliente con ese DNI/NIE/CIF.')
          : json(client({ taxId: '12345678Z' }), 201)
      },
      'GET /api/v1/clients/c1': () => json(client({ taxId: '12345678Z' })),
    })
    renderAt('/panel/clientes')
    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo cliente' }))
    const form = screen.getByRole('form', { name: 'Nuevo cliente' })
    await userEvent.type(within(form).getByLabelText('Nombre completo o razón social'), 'Lola Martín')
    await userEvent.type(within(form).getByLabelText('Identificación'), '12345678Z')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear cliente' }))
    expect(await within(form).findByText('Ya existe un cliente con ese DNI/NIE/CIF.')).toBeInTheDocument()
    expect(sent).toEqual({ fullName: 'Lola Martín', taxId: '12345678Z', notifyCompletionEmail: false }) // los campos vacíos no se envían

    await userEvent.click(within(form).getByRole('button', { name: 'Crear cliente' }))
    expect(await screen.findByRole('heading', { name: 'Lola Martín' })).toBeInTheDocument()
    expect(screen.getByText('Cliente creado. Añade ahora la persona atendida.')).toBeInTheDocument()
  })

  it('«Es el propio cliente» rellena la persona atendida con los datos del cliente', async () => {
    let sent: Record<string, unknown> = {}
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('ADMINISTRADOR'))),
      'GET /api/v1/clients/c1': () => json(client()),
      'POST /api/v1/clients/c1/recipients': (body) => {
        sent = body as Record<string, unknown>
        return json(client({ recipients: [{ id: 'r1', fullName: 'Lola Martín', birthDate: null, phone: '600112233',
          address: 'Calle Sol 3', postalCode: null, city: null, careNotes: null, status: 'ACTIVO', version: 0 }] }), 201)
      },
    })
    renderAt('/panel/clientes/c1')
    await userEvent.click(await screen.findByRole('button', { name: 'Añadir persona atendida' }))
    const form = screen.getByRole('form', { name: 'Persona atendida' })
    await userEvent.click(within(form).getByRole('button', { name: 'Es el propio cliente' }))
    await userEvent.click(within(form).getByRole('button', { name: 'Añadir' }))
    expect(await screen.findByText('Persona atendida añadida.')).toBeInTheDocument()
    expect(sent).toMatchObject({ fullName: 'Lola Martín', address: 'Calle Sol 3', phone: '600112233', birthDate: null })
  })
})

describe('trabajadores', () => {
  it('solo administración puede dar acceso a la app', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('COORDINADOR'))),
      'GET /api/v1/workers/w1': () => json(worker()),
    })
    renderAt('/panel/trabajadores/w1')
    expect(await screen.findByText('Pide a la administración que le dé acceso.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Dar acceso a la app' })).not.toBeInTheDocument()
  })

  it('administración da acceso con una contraseña inicial válida', async () => {
    let password = ''
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('ADMINISTRADOR'))),
      'GET /api/v1/workers/w1': () => json(worker()),
      'POST /api/v1/workers/w1/access': (body) => {
        password = (body as { password: string }).password
        return json(worker({ hasAccess: true }))
      },
    })
    renderAt('/panel/trabajadores/w1')
    await userEvent.click(await screen.findByRole('button', { name: 'Dar acceso a la app' }))
    const form = screen.getByRole('form', { name: 'Dar acceso' })
    // Viene una contraseña provisional generada y visible (formato xxxx-xxxx-xxxx); aquí se escribe otra
    expect((within(form).getByLabelText('Contraseña inicial') as HTMLInputElement).value).toMatch(/^[A-Za-z2-9]{4}-[A-Za-z2-9]{4}-[A-Za-z2-9]{4}$/)
    expect(within(form).getByLabelText('Contraseña inicial')).toHaveAttribute('type', 'text')
    await userEvent.clear(within(form).getByLabelText('Contraseña inicial'))
    await userEvent.type(within(form).getByLabelText('Contraseña inicial'), 'corta')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear acceso' }))
    expect(await within(form).findByText('Mínimo 12 caracteres')).toBeInTheDocument()
    await userEvent.clear(within(form).getByLabelText('Contraseña inicial'))
    await userEvent.type(within(form).getByLabelText('Contraseña inicial'), 'bienvenido pedro 1')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear acceso' }))
    expect(await screen.findByText(/Acceso creado/)).toBeInTheDocument()
    expect(password).toBe('bienvenido pedro 1')
  })

  it('la disponibilidad se edita por franjas y el error del servidor se muestra', async () => {
    let sent: unknown
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('COORDINADOR'))),
      'GET /api/v1/workers/w1': () => json(worker()),
      'PUT /api/v1/workers/w1/availability': (body) => {
        sent = body
        return problem(400, 'disponibilidad-invalida', 'Las franjas 09:00–14:00 y 13:00–16:00 del mismo día se solapan.')
      },
    })
    renderAt('/panel/trabajadores/w1')
    const section = (await screen.findByRole('heading', { name: 'Disponibilidad semanal' })).closest('section')!
    await userEvent.click(within(section).getByRole('button', { name: 'Editar' }))
    await userEvent.click(within(section).getByRole('button', { name: 'Añadir franja' }))
    await userEvent.click(within(section).getByRole('button', { name: 'Guardar disponibilidad' }))
    expect(await within(section).findByRole('alert')).toHaveTextContent('se solapan')
    expect(sent).toEqual([{ dayOfWeek: 1, start: '09:00', end: '14:00' }])
  })
})

describe('zona del trabajador', () => {
  it('solicita una ausencia y la ve pendiente', async () => {
    let sent: Record<string, unknown> = {}
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(worker()),
      'POST /api/v1/workers/me/absences': (body) => {
        sent = body as Record<string, unknown>
        return json(worker({ absences: [{ id: 'a1', workerId: 'w1', workerName: 'Pedro Gil', type: 'VACACIONES',
          startDate: '2099-08-01', endDate: '2099-08-15', days: 15, status: 'SOLICITADA', reason: null,
          createdAt: '2026-11-26T10:00:00Z', decidedAt: null }] }), 201)
      },
    })
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'Solicitar ausencia' }))
    const form = screen.getByRole('form', { name: 'Solicitar ausencia' })
    await userEvent.type(within(form).getByLabelText('Desde'), '2099-08-15')
    await userEvent.type(within(form).getByLabelText('Hasta (incluido)'), '2099-08-01')
    await userEvent.click(within(form).getByRole('button', { name: 'Enviar solicitud' }))
    expect(await within(form).findByText('La fecha de fin no puede ser anterior a la de inicio')).toBeInTheDocument()

    await userEvent.clear(within(form).getByLabelText('Desde'))
    await userEvent.type(within(form).getByLabelText('Desde'), '2099-08-01')
    await userEvent.clear(within(form).getByLabelText('Hasta (incluido)'))
    await userEvent.type(within(form).getByLabelText('Hasta (incluido)'), '2099-08-15')
    await userEvent.click(within(form).getByRole('button', { name: 'Enviar solicitud' }))
    expect(await screen.findByText('Solicitud enviada. La oficina te confirmará si se aprueba.')).toBeInTheDocument()
    expect(screen.getByText('Pendiente')).toBeInTheDocument()
    expect(sent).toEqual({ type: 'VACACIONES', startDate: '2099-08-01', endDate: '2099-08-15' })
  })

  it('si su usuario no está vinculado a una ficha, se le explica qué hacer', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(withPermissions('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => problem(404, 'perfil-no-vinculado',
        'Tu usuario no está vinculado a una ficha de trabajador. Avisa a la oficina.'),
    })
    renderAt('/trabajador')
    expect(await screen.findByRole('alert')).toHaveTextContent('Avisa a la oficina')
  })
})
