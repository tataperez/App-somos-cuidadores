import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { NotificationSettings } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { fromBase64Url } from '../lib/push'
import { json, mockApi, session, user } from '../test/mockApi'

function renderAt(path: string) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </AuthProvider>,
  )
}

const settings = (extra: Partial<NotificationSettings> = {}): NotificationSettings => ({
  emailEnabled: true, pushEnabled: true, email: null, accountEmail: 'trabajador@pv.test',
  emailAvailable: true, pushAvailable: true, devices: 0, ...extra,
})

const KEY = 'BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8'

/** Navegador con Push API simulada. */
function fakeBrowser(permission: NotificationPermission) {
  let current: { endpoint: string; options: { applicationServerKey: ArrayBuffer | null }; unsubscribe: () => Promise<boolean>; toJSON: () => unknown } | null = null
  const subscribe = vi.fn(async (opts: { applicationServerKey: Uint8Array }) => {
    current = {
      endpoint: 'https://fcm.googleapis.com/fcm/send/abc',
      options: { applicationServerKey: opts.applicationServerKey.buffer as ArrayBuffer },
      unsubscribe: async () => { current = null; return true },
      toJSON: () => ({ endpoint: 'https://fcm.googleapis.com/fcm/send/abc', keys: { p256dh: 'clave-navegador', auth: 'secreto' } }),
    }
    return current
  })
  const reg = { pushManager: { getSubscription: async () => current, subscribe } }
  const register = vi.fn(async () => reg)
  vi.stubGlobal('PushManager', function PushManager() {})
  vi.stubGlobal('Notification', { permission, requestPermission: vi.fn(async () => permission) })
  Object.defineProperty(navigator, 'serviceWorker', {
    configurable: true,
    value: { register, ready: Promise.resolve(reg), getRegistration: async () => (register.mock.calls.length ? reg : undefined) },
  })
  return { subscribe, register }
}

beforeEach(() => setAccessToken(null))
afterEach(() => {
  vi.unstubAllGlobals()
  Reflect.deleteProperty(navigator, 'serviceWorker')
})

describe('Fase 9 · avisos por correo y push', () => {
  it('elige recibir los avisos por correo y en otra dirección (validada)', async () => {
    const saved: unknown[] = []
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('ADMINISTRADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/notifications/me/preferences': () => json(settings({ accountEmail: 'admin@pv.test' })),
      'PUT /api/v1/notifications/me/preferences': (body) => {
        saved.push(body)
        return json(settings({ accountEmail: 'admin@pv.test', email: 'real@ejemplo.es' }))
      },
    })
    renderAt('/panel/cuenta')
    const form = await screen.findByRole('form', { name: 'Avisos por correo' }, { timeout: 15_000 })
    expect(within(form).getByRole('checkbox', { name: 'Recibir avisos por correo' })).toBeChecked()
    expect(within(form).getByText('Si lo dejas vacío, se enviarán a admin@pv.test.')).toBeInTheDocument()

    await userEvent.type(within(form).getByLabelText('Correo para avisos (opcional)'), 'no es un correo')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar' }))
    expect(await within(form).findByText('Escribe un correo válido o déjalo vacío')).toBeInTheDocument()
    expect(saved).toHaveLength(0)

    await userEvent.clear(within(form).getByLabelText('Correo para avisos (opcional)'))
    await userEvent.type(within(form).getByLabelText('Correo para avisos (opcional)'), 'real@ejemplo.es')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar' }))
    expect(await screen.findByText('Preferencias guardadas.')).toBeInTheDocument()
    expect(saved).toEqual([{ emailEnabled: true, pushEnabled: true, email: 'real@ejemplo.es' }])
  }, 60_000)

  it('sin correo ni push configurados en el servidor lo explica', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/notifications/me/preferences': () => json(settings({ emailAvailable: false, pushAvailable: false })),
    })
    renderAt('/trabajador/cuenta')
    expect(await screen.findByText('El envío de correos todavía no está configurado en el servidor.')).toBeInTheDocument()
    expect(screen.getByText('Los avisos push todavía no están configurados en el servidor.')).toBeInTheDocument()
  })

  it('activa el push en este dispositivo y lo registra en el servidor', async () => {
    const browser = fakeBrowser('granted')
    const subscriptions: unknown[] = []
    let devices = 0
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/notifications/me/preferences': () => json(settings({ devices })),
      'GET /api/v1/notifications/push/public-key': () => json({ publicKey: KEY }),
      'POST /api/v1/notifications/me/push-subscriptions': (body) => {
        subscriptions.push(body)
        devices = 1
        return new Response(null, { status: 204 })
      },
      'DELETE /api/v1/notifications/me/push-subscriptions': () => {
        devices = 0
        return new Response(null, { status: 204 })
      },
    })
    renderAt('/trabajador/cuenta')
    expect(await screen.findByText('No activados en este dispositivo.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Activar en este dispositivo' }))

    expect(await screen.findByText('Avisos push activados en este dispositivo.')).toBeInTheDocument()
    expect(browser.register).toHaveBeenCalledWith('/sw.js', { scope: '/' })
    const opts = browser.subscribe.mock.calls[0][0]
    expect(opts).toMatchObject({ userVisibleOnly: true })
    expect(Array.from(opts.applicationServerKey)).toEqual(Array.from(fromBase64Url(KEY)))
    expect(subscriptions).toEqual([{ endpoint: 'https://fcm.googleapis.com/fcm/send/abc',
      keys: { p256dh: 'clave-navegador', auth: 'secreto' } }])
    expect(await screen.findByText(/Activados en este dispositivo\. Tienes avisos push en 1 dispositivo\./)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Desactivar en este dispositivo' }))
    expect(await screen.findByText('Avisos push desactivados en este dispositivo.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Activar en este dispositivo' })).toBeInTheDocument()
  })

  it('si la persona bloquea los avisos, explica cómo permitirlos', async () => {
    fakeBrowser('denied')
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/notifications/me/unread-count': () => json({ unread: 0 }),
      'GET /api/v1/notifications/me/preferences': () => json(settings()),
      'GET /api/v1/notifications/push/public-key': () => json({ publicKey: KEY }),
    })
    renderAt('/trabajador/cuenta')
    expect(await screen.findByText('Los avisos están bloqueados para esta web en el navegador.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Activar en este dispositivo' }))
    expect(await screen.findByText(/Has bloqueado los avisos para esta web/)).toBeInTheDocument()
  })

  it('fromBase64Url decodifica la clave VAPID (65 bytes, sin comprimir)', () => {
    const k = fromBase64Url(KEY)
    expect(k).toHaveLength(65)
    expect(k[0]).toBe(4)
  })
})
