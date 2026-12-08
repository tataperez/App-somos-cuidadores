import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { resetInstallPromptForTests, type InstallPromptEvent } from '../lib/pwa'
import { json, mockApi, session, user } from '../test/mockApi'

const KEY = 'BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8'
/** Vitest se ejecuta desde admin-web/. */
const publicFile = (name: string) => join(process.cwd(), 'public', name)

function renderAt(path: string) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </AuthProvider>,
  )
}

/** API del trabajador mínima para «Mi agenda». */
function workerApi(extra: Record<string, Parameters<typeof mockApi>[0][string]> = {}) {
  return mockApi({
    'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
    'GET /api/v1/notifications/me/unread-count': () => json({ unread: 3 }),
    'GET /api/v1/workers/me': () => json({ id: 'w1', fullName: 'Toni', taxId: '12345678Z', email: null, phone: null, address: null,
      city: null, status: 'ACTIVO', hasAccess: true, createdAt: '2026-11-01T10:00:00Z', version: 0, qualifications: [], availability: [], absences: [] }),
    'GET /api/v1/workers/me/services': () => json([]),
    'GET /api/v1/workers/me/offers': () => json([]),
    'GET /api/v1/notifications/push/public-key': () => json({ publicKey: KEY }),
    ...extra,
  })
}

function setUserAgent(ua: string) {
  Object.defineProperty(navigator, 'userAgent', { configurable: true, get: () => ua })
}

function standalone(on: boolean) {
  vi.stubGlobal('matchMedia', (q: string) => ({ matches: on && q.includes('standalone'), media: q,
    addEventListener() {}, removeEventListener() {} }))
}

/** Push API simulada (sin suscripción previa). */
function pushBrowser() {
  let current: unknown = null
  const reg = { pushManager: {
    getSubscription: async () => current,
    subscribe: vi.fn(async () => {
      current = { endpoint: 'https://fcm.googleapis.com/fcm/send/x', options: { applicationServerKey: null },
        unsubscribe: async () => true, toJSON: () => ({ keys: { p256dh: 'k', auth: 'a' } }) }
      return current
    }),
  } }
  vi.stubGlobal('PushManager', function PushManager() {})
  vi.stubGlobal('Notification', { permission: 'default', requestPermission: vi.fn(async () => 'granted') })
  Object.defineProperty(navigator, 'serviceWorker', { configurable: true,
    value: { register: vi.fn(async () => reg), ready: Promise.resolve(reg), getRegistration: async () => reg } })
}

beforeEach(() => {
  setAccessToken(null)
  localStorage.clear()
  resetInstallPromptForTests(null)
  standalone(false)
})
afterEach(() => {
  vi.unstubAllGlobals()
  Reflect.deleteProperty(navigator, 'serviceWorker')
  Reflect.deleteProperty(navigator, 'userAgent')
  Reflect.deleteProperty(navigator, 'setAppBadge')
})

describe('Fase 11 · PWA', () => {
  it('el manifest describe una app instalable con iconos reales de los tamaños declarados', () => {
    const manifest = JSON.parse(readFileSync(publicFile('manifest.webmanifest'), 'utf-8'))
    expect(manifest).toMatchObject({ name: 'Somos Cuidadores PV', display: 'standalone', start_url: '/?origen=app',
      scope: '/', lang: 'es', theme_color: '#c62828' })
    const purposes = manifest.icons.map((i: { purpose: string }) => i.purpose)
    expect(purposes).toContain('maskable')
    for (const icon of [...manifest.icons, { src: '/icons/apple-touch-icon.png', sizes: '180x180' }, { src: '/icons/badge-96.png', sizes: '96x96' }]) {
      const png = readFileSync(publicFile(icon.src.slice(1)))
      expect(png.subarray(1, 4).toString('ascii'), icon.src).toBe('PNG')
      const [w, h] = icon.sizes.split('x').map(Number)
      expect([png.readUInt32BE(16), png.readUInt32BE(20)], icon.src).toEqual([w, h]) // cabecera IHDR
    }
    const html = readFileSync(publicFile('../index.html'), 'utf-8')
    expect(html).toContain('<link rel="manifest" href="/manifest.webmanifest" />')
    expect(html).toContain('<link rel="apple-touch-icon" href="/icons/apple-touch-icon.png" />')
    expect(html).toContain('name="theme-color"')
  })

  it('el service worker no guarda nunca respuestas de la API y tiene página sin conexión', () => {
    const sw = readFileSync(publicFile('sw.js'), 'utf-8')
    expect(sw).toContain("if (url.pathname.startsWith('/api/')) return")
    expect(sw).toContain("'/offline.html'")
    expect(readFileSync(publicFile('offline.html'), 'utf-8')).toContain('Sin conexión')
  })

  it('en Android ofrece «Instalar la app» con el aviso del navegador', async () => {
    const prompt = vi.fn(async () => undefined)
    resetInstallPromptForTests({ prompt, userChoice: Promise.resolve({ outcome: 'accepted' as const }) } as unknown as InstallPromptEvent)
    workerApi()
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'Instalar la app' }, { timeout: 15_000 }))
    expect(prompt).toHaveBeenCalledOnce()
    expect(screen.queryByRole('region', { name: 'Instala la app en tu teléfono' })).not.toBeInTheDocument()
  }, 60_000)

  it('en iPhone explica cómo añadirla a la pantalla de inicio; «Entendido» no la vuelve a mostrar', async () => {
    setUserAgent('Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 Version/17.4 Mobile/15E148 Safari/604.1')
    workerApi()
    const first = renderAt('/trabajador')
    const card = await screen.findByRole('region', { name: 'Instala la app en tu iPhone' })
    expect(card).toHaveTextContent('«Añadir a pantalla de inicio»')
    expect(card).toHaveTextContent('iOS 16.4')
    await userEvent.click(screen.getByRole('button', { name: 'Entendido' }))
    expect(screen.queryByRole('region', { name: 'Instala la app en tu iPhone' })).not.toBeInTheDocument()
    first.unmount()
    renderAt('/trabajador')
    expect(await screen.findByRole('heading', { name: /Hola,/ })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Instala la app en tu iPhone' })).not.toBeInTheDocument()
  })

  it('ya instalada, pide activar los avisos y registra el teléfono', async () => {
    standalone(true)
    pushBrowser()
    const subscribed: unknown[] = []
    workerApi({
      'POST /api/v1/notifications/me/push-subscriptions': (body) => {
        subscribed.push(body)
        return new Response(null, { status: 204 })
      },
    })
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'Activar avisos' }))
    expect(await screen.findByText(/Recibirás un aviso en el teléfono cuando haya servicios nuevos/)).toBeInTheDocument()
    expect(subscribed).toEqual([{ endpoint: 'https://fcm.googleapis.com/fcm/send/x', keys: { p256dh: 'k', auth: 'a' } }])
  })

  it('pone el número de avisos sin leer sobre el icono de la app', async () => {
    const setAppBadge = vi.fn(async () => undefined)
    Object.defineProperty(navigator, 'setAppBadge', { configurable: true, value: setAppBadge })
    workerApi()
    renderAt('/trabajador')
    expect(await screen.findByRole('link', { name: 'Avisos: 3 sin leer' })).toBeInTheDocument()
    expect(setAppBadge).toHaveBeenCalledWith(3)
  })
})
