import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from './api/http'
import type { Role } from './api/types'
import { AppRoutes } from './App'
import { AuthProvider } from './auth/AuthProvider'
import { json, mockApi, problem, session, user } from './test/mockApi'

const ping = () => json({ application: 'pv', version: '0.1.0', timezone: 'Europe/Madrid', serverTime: '2026-07-01T12:00:00+02:00' })

function renderAt(path: string) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </AuthProvider>,
  )
}

/** Sesión existente (cookie válida) con el rol indicado. */
function loggedInAs(role: Role, extra: Record<string, () => Response> = {}) {
  return mockApi({
    'POST /api/v1/auth/refresh': () => json(session(user(role))),
    'GET /api/v1/system/ping': ping,
    'GET /api/v1/users': () => json([user('ADMINISTRADOR'), user('TRABAJADOR')]),
    ...extra,
  })
}

beforeEach(() => setAccessToken(null))
afterEach(() => vi.unstubAllGlobals())

describe('acceso y rutas por rol', () => {
  it('sin sesión, cualquier ruta protegida lleva al login', async () => {
    mockApi({ 'POST /api/v1/auth/refresh': () => problem(401, 'sesion-invalida', 'x') })
    renderAt('/panel/usuarios')
    expect(await screen.findByRole('heading', { name: 'Bienvenido de nuevo' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Entrar' })).toBeInTheDocument()
  })

  it('el login valida los campos antes de llamar al servidor', async () => {
    const api = mockApi({ 'POST /api/v1/auth/refresh': () => problem(401, 'x', 'x') })
    renderAt('/login')
    await userEvent.click(await screen.findByRole('button', { name: 'Entrar' }))
    expect(await screen.findByText('Escribe tu correo electrónico')).toBeInTheDocument()
    expect(screen.getByText('Escribe tu contraseña')).toBeInTheDocument()
    expect(api.count('POST /api/v1/auth/login')).toBe(0)
  })

  it('el login permite ver la contraseña y muestra que está entrando mientras espera al servidor', async () => {
    let answer: (r: Response) => void = () => undefined
    mockApi({
      'POST /api/v1/auth/refresh': () => problem(401, 'x', 'x'),
      'POST /api/v1/auth/login': () => new Promise<Response>((resolve) => { answer = resolve }),
    })
    renderAt('/login')
    const password = await screen.findByLabelText('Contraseña')
    expect(password).toHaveAttribute('type', 'password')
    const toggle = screen.getByRole('button', { name: 'Mostrar contraseña' })
    await userEvent.click(toggle)
    expect(password).toHaveAttribute('type', 'text')
    expect(screen.getByRole('button', { name: 'Ocultar contraseña' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(screen.getByRole('button', { name: 'Ocultar contraseña' }))
    expect(password).toHaveAttribute('type', 'password')

    await userEvent.type(screen.getByLabelText('Correo electrónico'), 'ana@pv.test')
    await userEvent.type(password, 'una contraseña larga')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    const busy = await screen.findByRole('button', { name: 'Entrando…' })
    expect(busy).toBeDisabled()
    answer(problem(401, 'credenciales-invalidas', 'Correo o contraseña incorrectos.'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Correo o contraseña incorrectos.')
    expect(screen.getByRole('button', { name: 'Entrar' })).toBeEnabled()
  })

  it('muestra el mensaje del servidor si las credenciales no son válidas', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => problem(401, 'x', 'x'),
      'POST /api/v1/auth/login': () => problem(401, 'credenciales-invalidas', 'Correo o contraseña incorrectos.'),
    })
    renderAt('/login')
    await userEvent.type(await screen.findByLabelText('Correo electrónico'), 'ana@pv.test')
    await userEvent.type(screen.getByLabelText('Contraseña'), 'mala')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Correo o contraseña incorrectos.')
  })

  it('tras iniciar sesión, un trabajador va a su agenda y vuelve a la ruta que pidió si le corresponde', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => problem(401, 'x', 'x'),
      'POST /api/v1/auth/login': () => json(session(user('TRABAJADOR'))),
    })
    renderAt('/login')
    await userEvent.type(await screen.findByLabelText('Correo electrónico'), 'toni@pv.test')
    await userEvent.type(screen.getByLabelText('Contraseña'), 'una contraseña larga')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    expect(await screen.findByRole('heading', { name: 'Hola, Toni Trabajador' })).toBeInTheDocument()
  })

  it('administración ve el panel con la sección Usuarios', async () => {
    loggedInAs('ADMINISTRADOR')
    renderAt('/')
    expect(await screen.findByRole('heading', { name: 'Hola, Ana Admin' })).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: 'Principal' })
    expect(within(nav).getByRole('link', { name: 'Usuarios' })).toBeInTheDocument()
    expect(await screen.findByText('Conectado')).toBeInTheDocument()
  })

  it('en móvil la oficina usa un menú desplegable que se cierra al elegir sección o con Escape', async () => {
    loggedInAs('ADMINISTRADOR')
    renderAt('/panel')
    const toggle = await screen.findByRole('button', { name: 'Menú' })
    expect(toggle).toHaveAttribute('aria-expanded', 'false')
    expect(screen.queryByRole('navigation', { name: 'Menú principal' })).not.toBeInTheDocument()

    await userEvent.click(toggle)
    const menu = screen.getByRole('navigation', { name: 'Menú principal' })
    expect(toggle).toHaveAttribute('aria-expanded', 'true')
    expect(within(menu).getByRole('link', { name: 'Inicio' })).toHaveFocus()
    expect(within(menu).getByRole('button', { name: 'Cerrar sesión' })).toBeInTheDocument()
    await userEvent.click(within(menu).getByRole('link', { name: 'Usuarios' }))
    expect(await screen.findByRole('heading', { name: 'Usuarios' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Menú principal' })).not.toBeInTheDocument()

    await userEvent.click(toggle)
    await userEvent.keyboard('{Escape}')
    expect(screen.queryByRole('navigation', { name: 'Menú principal' })).not.toBeInTheDocument()
    expect(toggle).toHaveFocus()
  })

  it('el trabajador, con solo dos secciones, mantiene las pestañas sin botón de menú', async () => {
    loggedInAs('TRABAJADOR')
    renderAt('/trabajador')
    expect(await screen.findByRole('heading', { name: 'Hola, Toni Trabajador' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Menú' })).not.toBeInTheDocument()
  })

  it('coordinación no ve Usuarios y, si entra por URL, recibe "Sin permiso"', async () => {
    loggedInAs('COORDINADOR')
    renderAt('/panel/usuarios')
    expect(await screen.findByRole('heading', { name: 'Sin permiso' })).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: 'Principal' })
    expect(within(nav).queryByRole('link', { name: 'Usuarios' })).not.toBeInTheDocument()
  })

  it('un trabajador que intenta entrar al panel vuelve a su agenda', async () => {
    loggedInAs('TRABAJADOR')
    renderAt('/panel/usuarios')
    expect(await screen.findByRole('heading', { name: 'Hola, Toni Trabajador' })).toBeInTheDocument()
  })

  it('cerrar sesión llama al servidor y vuelve al login', async () => {
    const api = loggedInAs('ADMINISTRADOR', { 'POST /api/v1/auth/logout': () => new Response(null, { status: 204 }) })
    renderAt('/panel')
    await userEvent.click(await screen.findByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('button', { name: 'Entrar' })).toBeInTheDocument()
    expect(api.count('POST /api/v1/auth/logout')).toBe(1)
  })

  it('si la sesión caduca mientras se usa, vuelve al login con un aviso', async () => {
    let refreshes = 0
    mockApi({
      'POST /api/v1/auth/refresh': () => (++refreshes === 1 ? json(session(user('ADMINISTRADOR'))) : problem(401, 'x', 'x')),
      'GET /api/v1/system/ping': ping,
      'GET /api/v1/users': () => problem(401, 'no-autenticado', 'Inicia sesión'),
    })
    renderAt('/panel/usuarios')
    expect(await screen.findByText('Tu sesión ha caducado. Vuelve a iniciar sesión.')).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Entrar' })).toBeInTheDocument())
  })
})

describe('gestión de usuarios', () => {
  it('crea un usuario y lo muestra en la lista', async () => {
    const created = user('TRABAJADOR', { id: 'nuevo', email: 'luis@pv.test', fullName: 'Luis Nuevo' })
    let list = [user('ADMINISTRADOR')]
    let sent: unknown
    loggedInAs('ADMINISTRADOR', {
      'GET /api/v1/users': () => json(list),
    })
    const fetchMock = vi.mocked(fetch)
    const base = fetchMock.getMockImplementation()!
    fetchMock.mockImplementation(async (input, init) => {
      if (init?.method === 'POST' && String(input).endsWith('/api/v1/users')) {
        sent = JSON.parse(String(init.body))
        list = [...list, created]
        return json(created, 201)
      }
      return base(input, init)
    })

    renderAt('/panel/usuarios')
    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo usuario' }))
    const form = screen.getByRole('form', { name: 'Nuevo usuario' })
    await userEvent.type(within(form).getByLabelText('Nombre completo'), 'Luis Nuevo')
    await userEvent.type(within(form).getByLabelText('Correo electrónico'), 'luis@pv.test')
    // Viene una contraseña provisional generada y visible (formato xxxx-xxxx-xxxx); aquí se escribe otra
    expect((within(form).getByLabelText('Contraseña inicial') as HTMLInputElement).value).toMatch(/^[A-Za-z2-9]{4}-[A-Za-z2-9]{4}-[A-Za-z2-9]{4}$/)
    expect(within(form).getByLabelText('Contraseña inicial')).toHaveAttribute('type', 'text')
    await userEvent.clear(within(form).getByLabelText('Contraseña inicial'))
    await userEvent.type(within(form).getByLabelText('Contraseña inicial'), 'contraseña inicial 1')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear usuario' }))

    expect(await screen.findByText(/^Usuario luis@pv.test creado. Contraseña provisional: contraseña inicial 1/)).toBeInTheDocument()
    expect(await screen.findByText('Luis Nuevo')).toBeInTheDocument()
    expect(sent).toEqual({ fullName: 'Luis Nuevo', email: 'luis@pv.test', role: 'TRABAJADOR', password: 'contraseña inicial 1' })
  })

  it('valida la contraseña inicial en el navegador y muestra el correo duplicado junto al campo', async () => {
    loggedInAs('ADMINISTRADOR', {
      'POST /api/v1/users': () => problem(409, 'email-duplicado', 'Ya existe un usuario con ese correo electrónico.'),
    })
    renderAt('/panel/usuarios')
    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo usuario' }))
    const form = screen.getByRole('form', { name: 'Nuevo usuario' })
    await userEvent.type(within(form).getByLabelText('Nombre completo'), 'Ana')
    await userEvent.type(within(form).getByLabelText('Correo electrónico'), 'administrador@pv.test')
    // Viene una contraseña provisional generada y visible (formato xxxx-xxxx-xxxx); aquí se escribe otra
    expect((within(form).getByLabelText('Contraseña inicial') as HTMLInputElement).value).toMatch(/^[A-Za-z2-9]{4}-[A-Za-z2-9]{4}-[A-Za-z2-9]{4}$/)
    expect(within(form).getByLabelText('Contraseña inicial')).toHaveAttribute('type', 'text')
    await userEvent.clear(within(form).getByLabelText('Contraseña inicial'))
    await userEvent.type(within(form).getByLabelText('Contraseña inicial'), 'corta')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear usuario' }))
    expect(await within(form).findByText('Mínimo 12 caracteres')).toBeInTheDocument()

    await userEvent.clear(within(form).getByLabelText('Contraseña inicial'))
    await userEvent.type(within(form).getByLabelText('Contraseña inicial'), 'contraseña larga 1')
    await userEvent.click(within(form).getByRole('button', { name: 'Crear usuario' }))
    expect(await within(form).findByText('Ya existe un usuario con ese correo electrónico.')).toBeInTheDocument()
  })

  it('no permite cambiar el propio rol ni desactivarse', async () => {
    loggedInAs('ADMINISTRADOR', { 'GET /api/v1/users': () => json([user('ADMINISTRADOR')]) })
    renderAt('/panel/usuarios')
    const row = (await screen.findByText('(tú)')).closest('li')!
    expect(within(row).getByLabelText('Rol')).toBeDisabled()
    expect(within(row).queryByRole('button', { name: 'Desactivar' })).not.toBeInTheDocument()
  })
})

describe('contraseña provisional', () => {
  it('con contraseña provisional, la app obliga a cambiarla antes de seguir y luego vuelve al login', async () => {
    const api = mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR', { mustChangePassword: true }))),
      'GET /api/v1/system/ping': ping,
      'POST /api/v1/auth/password': () => new Response(null, { status: 204 }),
      'POST /api/v1/auth/logout': () => new Response(null, { status: 204 }),
    })
    renderAt('/trabajador')
    expect(await screen.findByRole('heading', { name: 'Elige tu contraseña' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Mi agenda' })).not.toBeInTheDocument()

    await userEvent.type(screen.getByLabelText('Contraseña provisional (la del correo)'), 'abcd-EFGH-2345')
    await userEvent.type(screen.getByLabelText('Nueva contraseña'), 'mi frase nueva 2026')
    await userEvent.type(screen.getByLabelText('Repite la nueva contraseña'), 'mi frase nueva 2026')
    await userEvent.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))

    await waitFor(() => expect(api.count('POST /api/v1/auth/password')).toBe(1))
    expect(await screen.findByRole('heading', { name: 'Bienvenido de nuevo' })).toBeInTheDocument()
  })

  it('el enlace del correo abre «Elige tu contraseña» sin haber entrado y la cambia en un paso', async () => {
    const api = mockApi({
      'POST /api/v1/auth/refresh': () => problem(401, 'x', 'x'),
      'GET /api/v1/system/ping': ping,
      'POST /api/v1/auth/login': () => json(session(user('TRABAJADOR', { mustChangePassword: true }))),
      'POST /api/v1/auth/password': () => new Response(null, { status: 204 }),
    })
    renderAt('/cambiar-contrasena')
    expect(await screen.findByRole('heading', { name: 'Elige tu contraseña' })).toBeInTheDocument()

    await userEvent.type(screen.getByLabelText('Correo electrónico'), 'ana@pv.test')
    await userEvent.type(screen.getByLabelText('Contraseña provisional (la del correo)'), 'abcd-EFGH-2345')
    await userEvent.type(screen.getByLabelText('Nueva contraseña'), 'mi frase nueva 2026')
    await userEvent.type(screen.getByLabelText('Repite la nueva contraseña'), 'mi frase nueva 2026')
    await userEvent.click(screen.getByRole('button', { name: 'Guardar contraseña' }))

    await waitFor(() => expect(api.count('POST /api/v1/auth/password')).toBe(1))
    expect(api.count('POST /api/v1/auth/login')).toBe(1)
    expect(await screen.findByRole('heading', { name: 'Bienvenido de nuevo' })).toBeInTheDocument()
    expect(screen.getByText('Contraseña cambiada. Inicia sesión con la nueva contraseña.')).toBeInTheDocument()
  })

  it('con la provisional equivocada no cambia nada y lo dice', async () => {
    const api = mockApi({
      'POST /api/v1/auth/refresh': () => problem(401, 'x', 'x'),
      'GET /api/v1/system/ping': ping,
      'POST /api/v1/auth/login': () => problem(401, 'credenciales-invalidas', 'Correo o contraseña incorrectos.'),
    })
    renderAt('/cambiar-contrasena')
    await userEvent.type(await screen.findByLabelText('Correo electrónico'), 'ana@pv.test')
    await userEvent.type(screen.getByLabelText('Contraseña provisional (la del correo)'), 'mal')
    await userEvent.type(screen.getByLabelText('Nueva contraseña'), 'mi frase nueva 2026')
    await userEvent.type(screen.getByLabelText('Repite la nueva contraseña'), 'mi frase nueva 2026')
    await userEvent.click(screen.getByRole('button', { name: 'Guardar contraseña' }))
    expect(await screen.findByText('Correo o contraseña incorrectos.')).toBeInTheDocument()
    expect(api.count('POST /api/v1/auth/password')).toBe(0)
  })
})
