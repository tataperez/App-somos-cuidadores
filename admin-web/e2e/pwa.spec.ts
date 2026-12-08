import { expect, test } from '@playwright/test'

/**
 * Fase 11: la app es instalable (Android, iPhone, escritorio) y funciona como PWA.
 * Necesita la versión de PRODUCCIÓN (caché real del service worker):
 *   npm run build && npx vite preview        →  E2E_BASE_URL=http://localhost:4173
 */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''

test.skip(!process.env.E2E_BASE_URL?.includes(':4173'), 'Ejecutar contra la vista previa de producción (E2E_BASE_URL=http://localhost:4173)')

test('la app es instalable, no guarda datos de la API y funciona sin conexión', async ({ page, context, request }, info) => {
  test.setTimeout(120_000)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase11-${info.project.name}-${n}.png`, fullPage: true })

  // Manifest e iconos que se instalan
  const manifest = await (await request.get('/manifest.webmanifest')).json()
  expect(manifest.display).toBe('standalone')
  for (const icon of [...manifest.icons.map((i: { src: string }) => i.src), '/icons/apple-touch-icon.png', '/icons/badge-96.png']) {
    const r = await request.get(icon)
    expect(r.status(), icon).toBe(200)
    expect(r.headers()['content-type'], icon).toContain('image/png')
  }

  // El service worker se instala y controla la página
  await page.goto('/login')
  await expect(page.getByRole('button', { name: 'Entrar' })).toBeVisible()
  await page.evaluate(() => navigator.serviceWorker.ready.then(() => undefined))
  await page.reload()
  expect(await page.evaluate(() => navigator.serviceWorker.controller?.scriptURL)).toMatch(/\/sw\.js$/)

  // El propio Chromium confirma que se puede instalar (manifest, iconos, service worker)
  const cdp = await context.newCDPSession(page)
  const { installabilityErrors } = await cdp.send('Page.getInstallabilityErrors') as { installabilityErrors: { errorId: string }[] }
  // «in-incognito»: Playwright abre perfiles de incógnito, donde no se instala nada; cualquier otro motivo es un fallo
  expect(installabilityErrors.map((e) => e.errorId).filter((id) => id !== 'in-incognito')).toEqual([])
  const appManifest = await cdp.send('Page.getAppManifest') as { errors: unknown[]; url: string }
  expect(appManifest.errors).toEqual([])
  await shot('1-inicio')

  // Iniciar sesión hace llamadas a la API: ninguna respuesta de la API queda en la caché del teléfono
  if (ADMIN_EMAIL && ADMIN_PASSWORD) {
    await page.getByLabel('Correo electrónico').fill(ADMIN_EMAIL)
    await page.getByLabel('Contraseña').fill(ADMIN_PASSWORD)
    await page.getByRole('button', { name: 'Entrar' }).click()
    await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible()
  }
  const cached = await page.evaluate(async () => {
    const urls: string[] = []
    for (const key of await caches.keys()) {
      for (const req of await (await caches.open(key)).keys()) urls.push(new URL(req.url).pathname)
    }
    return urls
  })
  expect(cached).toContain('/offline.html')
  expect(cached.some((u) => u.startsWith('/assets/') && u.endsWith('.js'))).toBe(true)
  expect(cached.filter((u) => u.startsWith('/api/'))).toEqual([])

  // Sin conexión: página que lo explica; al volver la conexión, «Reintentar» abre la app
  await context.setOffline(true)
  await page.goto('/trabajador').catch(() => undefined)
  await expect(page.getByRole('heading', { name: 'Sin conexión' })).toBeVisible()
  await shot('2-sin-conexion')
  await context.setOffline(false)
  await page.getByRole('button', { name: 'Reintentar' }).click()
  await expect(page.getByRole('heading', { name: 'Sin conexión' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: /Somos Cuidadores PV/ })).toBeVisible() // logotipo de la cabecera
})

test('nginx de producción sirve el service worker sin caché', async () => {
  // Comprobación de la configuración (el contenedor de producción se prueba al desplegar, Fase 13)
  const { readFileSync } = await import('node:fs')
  const conf = readFileSync('nginx.conf', 'utf-8')
  expect(conf).toMatch(/location = \/sw\.js \{[^}]*Cache-Control "no-cache"/)
  expect(conf).toMatch(/location = \/manifest\.webmanifest \{[^}]*application\/manifest\+json/)
  expect(conf).toMatch(/location \/assets\/ \{[^}]*immutable/)
})
