import { expect, test, type Page } from '@playwright/test'
import { goToSection, signIn } from './nav'

/** Mide el sonido real que genera el navegador (nivel de salida), no solo que se haya pulsado un botón. */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')
// El contador de avisos se simula: sin service worker, para que todas las peticiones pasen por la prueba
test.use({ serviceWorkers: 'block' })

type Meter = { peak: number; first: number; last: number }
const readMeter = (page: Page) => page.evaluate(() => (window as unknown as { meter: Meter }).meter)
const resetMeter = (page: Page) => page.evaluate(() => {
  Object.assign((window as unknown as { meter: Meter }).meter, { peak: 0, first: 0, last: 0 })
})

test('la alarma suena fuerte y larga, salta con un aviso nuevo y se calla al tocar', async ({ page }) => {
  test.setTimeout(120_000)
  await page.addInitScript(() => {
    const meter = { peak: 0, first: 0, last: 0 }
    ;(window as unknown as { meter: typeof meter }).meter = meter
    const analysers = new WeakMap<BaseAudioContext, AnalyserNode>()
    const connect = AudioNode.prototype.connect as (this: AudioNode, ...args: unknown[]) => AudioNode
    AudioNode.prototype.connect = function (this: AudioNode, ...args: unknown[]) {
      if (args[0] instanceof AudioDestinationNode) {
        let a = analysers.get(this.context)
        if (!a) {
          a = this.context.createAnalyser()
          analysers.set(this.context, a)
          const data = new Float32Array(a.fftSize)
          const node = a
          setInterval(() => {
            node.getFloatTimeDomainData(data)
            const level = data.reduce((m, v) => Math.max(m, Math.abs(v)), 0)
            if (level > 0.05) {
              meter.first ||= performance.now()
              meter.last = performance.now()
              meter.peak = Math.max(meter.peak, level)
            }
          }, 20)
        }
        connect.call(this, a)
      }
      return connect.apply(this, args)
    } as typeof AudioNode.prototype.connect
  })
  let unread = 0
  await page.route('**/api/v1/notifications/me/unread-count', (r) => r.fulfill({ json: { unread } }))

  await page.goto('/')
  await signIn(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  // En escritorio, «Mi cuenta» está junto al nombre; en móvil, dentro del menú
  const account = page.getByRole('link', { name: /Mi cuenta/ })
  await account.or(page.getByRole('button', { name: 'Menú', exact: true })).first().waitFor()
  if (await account.isVisible()) await account.click()
  else await goToSection(page, 'Mi cuenta')
  await expect(page.getByLabel('Tono')).toHaveValue('alarma')

  await page.getByRole('button', { name: 'Probar sonido' }).click()
  await page.waitForTimeout(7_000)
  const tried = await readMeter(page)
  expect(tried.peak).toBeGreaterThan(0.6)
  expect(tried.last - tried.first).toBeGreaterThan(5_000)

  // Llega un aviso nuevo: suena sola
  await resetMeter(page)
  unread = 1
  await page.evaluate(() => window.dispatchEvent(new Event('pv-avisos-cambiados')))
  await expect.poll(async () => (await readMeter(page)).peak).toBeGreaterThan(0.6)

  // Al tocar la pantalla se calla
  await page.getByRole('heading', { name: 'Sonido en la app' }).click()
  await page.waitForTimeout(300)
  await resetMeter(page)
  await page.waitForTimeout(1_200)
  expect((await readMeter(page)).peak).toBe(0)

  // Apagado: un aviso nuevo no suena
  await page.getByLabel('Sonar al llegar un aviso nuevo').uncheck()
  unread = 2
  await page.evaluate(() => window.dispatchEvent(new Event('pv-avisos-cambiados')))
  await expect(page.getByRole('link', { name: 'Avisos: 2 sin leer' })).toBeVisible()
  await page.waitForTimeout(1_000)
  expect((await readMeter(page)).peak).toBe(0)
})
