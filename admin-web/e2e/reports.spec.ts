import { expect, test } from '@playwright/test'
import { goToSection, signOut, completeProvisionalIfAsked } from './nav'

/** Fase 10: panel de inicio con datos reales e informes de actividad y económico, con su descarga a Excel. */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''
const PASSWORD = 'prueba e2e segura 1'

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

test('el inicio y los informes muestran datos reales y se descargan', async ({ page, request }, info) => {
  test.setTimeout(150_000)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase10-${info.project.name}-${n}.png`, fullPage: true })

  // Las cifras del inicio son las mismas que devuelve el servidor
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const dashboard = await (await request.get('/api/v1/dashboard', { headers })).json()

  await page.goto('/login')
  await page.getByLabel('Correo electrónico').fill(ADMIN_EMAIL)
  await page.getByLabel('Contraseña').fill(ADMIN_PASSWORD)
  await page.getByRole('button', { name: 'Entrar' }).click()
  const today = page.getByRole('region', { name: /^Hoy, / })
  await expect(today).toBeVisible()
  await expect(today.getByRole('link', { name: /Servicios/ }).first()).toContainText(String(dashboard.today.total))
  await expect(page.getByRole('region', { name: 'Por resolver' }).getByRole('link', { name: /Km por revisar/ }))
    .toContainText(String(dashboard.reviews.kmPending))
  await expect(page.getByRole('region', { name: 'Este mes, hasta hoy' }).getByRole('link', { name: /Servicios realizados/ }))
    .toContainText(String(dashboard.month.done))
  const chart = page.getByRole('region', { name: 'Carga de los próximos 14 días' })
  await expect(chart.getByRole('list', { name: 'Leyenda' })).toContainText('Sin asignar')
  await chart.getByText('Ver como tabla').click()
  await expect(chart.getByRole('table').locator('tbody tr')).toHaveCount(14)
  await shot('1-inicio')

  // Control mensual (pestaña por defecto) y luego el informe de actividad del mes y su CSV
  await goToSection(page, 'Informes')
  await expect(page.getByRole('region', { name: 'Por cliente' })).toBeVisible()
  await expect(page.getByText('Importe facturable')).toBeVisible()
  await page.getByRole('tab', { name: 'Actividad' }).click()
  const summary = page.getByLabel('Resumen de actividad')
  await expect(summary).toContainText('Servicios programados')
  await expect(summary).toContainText('Puntualidad')
  const activityFile = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Descargar Excel (CSV)' }).click()
  const activity = await activityFile
  expect(activity.suggestedFilename()).toMatch(/^actividad-.*\.csv$/)
  const activityText = Buffer.concat(await (await activity.createReadStream()).toArray() as Buffer[]).toString('utf8')
  expect(activityText).toContain('Informe de actividad')
  expect(activityText).toContain('Servicios programados;')
  await shot('2-actividad')

  // Pestaña económica y su CSV
  await page.getByRole('tab', { name: 'Económico' }).click()
  await expect(page.getByLabel('Resumen del periodo')).toContainText('Ingresos (cobro a clientes)')
  const financeFile = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Descargar Excel (CSV)' }).click()
  const finance = await financeFile
  expect(finance.suggestedFilename()).toMatch(/^economico-.*\.csv$/)
  const financeText = Buffer.concat(await (await finance.createReadStream()).toArray() as Buffer[]).toString('utf8')
  expect(financeText).toContain('Informe económico')
  await shot('3-economico')

  // La coordinación ve la actividad, pero no la pestaña económica ni los cobros
  const email = `e2e-coord-${info.project.name}-${Date.now()}@pv.test`
  const created = await request.post('/api/v1/users', { headers, data: { email, fullName: 'Coordinación E2E', role: 'COORDINADOR', password: PASSWORD } })
  expect(created.status()).toBe(201)
  await signOut(page)
  await page.getByLabel('Correo electrónico').fill(email)
  await page.getByLabel('Contraseña').fill(PASSWORD)
  await page.getByRole('button', { name: 'Entrar' }).click()
  await completeProvisionalIfAsked(page, email, PASSWORD)
  await expect(page.getByRole('region', { name: /^Hoy, / })).toBeVisible()
  await expect(page.getByRole('region', { name: 'Cobros' })).toHaveCount(0)
  await goToSection(page, 'Informes')
  // Control mensual sin dinero
  await expect(page.getByRole('region', { name: 'Por cliente' })).toBeVisible()
  await expect(page.getByText('Importe facturable')).toHaveCount(0)
  await page.getByRole('tab', { name: 'Actividad' }).click()
  await expect(page.getByLabel('Resumen de actividad')).toBeVisible()
  await expect(page.getByRole('tab', { name: 'Económico' })).toHaveCount(0)
})
