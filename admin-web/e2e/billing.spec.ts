import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

async function login(page: Page) {
  await page.goto('/login')
  await page.getByLabel('Correo electrónico').fill(ADMIN_EMAIL)
  await page.getByLabel('Contraseña').fill(ADMIN_PASSWORD)
  await page.getByRole('button', { name: 'Entrar' }).click()
  await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible()
}

function dni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

/** Día y hora de Madrid dentro de {@code minutes} minutos (negativo = hace): ["2026-11-29", "17:35"]. */
function madrid(minutes: number): [string, string] {
  const s = new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
  }).format(new Date(Date.now() + minutes * 60_000))
  const [day, time] = s.split(' ')
  return [day, time]
}

/**
 * Por la API: trabajador y cliente con sus tarifas propias (12 €/h y 20 €/h) y un servicio de 1 h ya realizado
 * (las horas reales las registra la oficina: de hace 2 h a hace 1 h).
 */
async function seed(request: APIRequestContext, tag: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia Liquidación ${tag}` } })).json()
  const withRecipient = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: `Carmen Liquidación ${tag}`, address: 'Calle Alcalá 100', postalCode: '28009', city: 'Madrid' },
  })).json()
  const workerName = `Lucía Liquidación ${tag}`
  const worker = await (await request.post('/api/v1/workers', { headers, data: { fullName: workerName, taxId: dni() } })).json()
  const [today] = madrid(0)
  const rate = async (data: object) => {
    const r = await request.post('/api/v1/rates', { headers, data: { ...data, validFrom: '2026-01-01' } })
    expect(r.status(), await r.text()).toBe(201)
  }
  await rate({ party: 'TRABAJADOR', partyId: worker.id, hourlyAmount: 12, perKmAmount: 0.25 })
  await rate({ party: 'CLIENTE', partyId: client.id, hourlyAmount: 20, perKmAmount: 0.4 })

  const [date, startTime] = madrid(5)
  const [, endTime] = madrid(65)
  const service = await (await request.post('/api/v1/services', {
    headers, data: { careRecipientId: withRecipient.recipients[0].id, serviceTypeId: typeId, date, startTime, endTime },
  })).json()
  expect((await request.post(`/api/v1/services/${service.id}/assign`, { headers, data: { workerId: worker.id } })).status()).toBe(200)
  const [realDay, realStart] = madrid(-120)
  const [, realEnd] = madrid(-60)
  const done = await request.put(`/api/v1/services/${service.id}/execution`, {
    headers, data: { date: realDay, startTime: realStart, endTime: realEnd, reason: 'Parte en papel' },
  })
  expect(done.status(), await done.text()).toBe(200)
  return { workerName, clientName: client.fullName as string, today, serviceDay: date }
}

test('la administración liquida a la trabajadora, la aprueba, la paga y descarga el Excel', async ({ page, request }, info) => {
  const tag = `${info.project.name}-${Date.now()}`
  const { workerName, today, serviceDay } = await seed(request, tag)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase8-${info.project.name}-${n}.png`, fullPage: true })

  await login(page)
  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Tarifas' }).click()
  await expect(page.getByRole('list', { name: 'Lista de tarifas' })).toContainText(workerName)
  await shot('1-tarifas')

  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Liquidaciones' }).click()
  await page.getByRole('button', { name: 'Nueva liquidación' }).click()
  const form = page.getByRole('form', { name: 'Nueva liquidación' })
  await form.getByLabel('Buscar trabajador').fill(workerName)
  await expect(form.getByRole('option', { name: workerName })).toBeAttached()
  await form.getByLabel('Trabajador', { exact: true }).selectOption({ label: workerName })
  await form.getByLabel('Desde').fill(today)
  await form.getByLabel('Hasta').fill(serviceDay)
  await form.getByRole('button', { name: 'Calcular borrador' }).click()

  await expect(page.getByRole('heading', { name: workerName })).toBeVisible()
  const table = page.getByRole('table', { name: 'Servicios liquidados' })
  await expect(table).toContainText(`Carmen Liquidación ${tag}`)
  await expect(table).toContainText('1 h')
  await expect(page.getByLabel('Total')).toHaveText('Total: 12,00 €')
  await shot('2-borrador')

  await page.getByRole('button', { name: 'Añadir ajuste' }).click()
  const adjust = page.getByRole('form', { name: 'Añadir ajuste' })
  await adjust.getByLabel('Importe (€)').fill('3,50')
  await adjust.getByLabel('Motivo').fill('Plus de desplazamiento')
  await adjust.getByRole('button', { name: 'Guardar ajuste' }).click()
  await expect(page.getByLabel('Total')).toHaveText('Total: 15,50 €')

  await page.getByRole('button', { name: 'Aprobar' }).click()
  await expect(page.getByText('Aprobada: las cifras quedan fijadas.')).toBeVisible()
  await page.getByRole('button', { name: 'Registrar pago' }).click()
  const pay = page.getByRole('form', { name: 'Registrar pago' })
  await expect(pay.getByLabel('Importe (€)')).toHaveValue('15,5')
  await pay.getByRole('button', { name: 'Registrar pago' }).click()
  await expect(page.getByText('Pago registrado.')).toBeVisible()
  await expect(page.getByText('Pagada', { exact: true })).toBeVisible()
  await shot('3-pagada')

  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Descargar Excel (CSV)' }).click()
  const file = await download
  expect(file.suggestedFilename()).toMatch(/\.csv$/)
  const csv = await (await file.createReadStream()).toArray()
  const text = Buffer.concat(csv as Buffer[]).toString('utf8')
  expect(text).toContain('Plus de desplazamiento')
  expect(text).toContain('TOTAL;15,50')

  // El mismo servicio ya no entra en otra liquidación de la trabajadora
  await page.goto('/panel/liquidaciones')
  await page.getByRole('button', { name: 'Nueva liquidación' }).click()
  const again = page.getByRole('form', { name: 'Nueva liquidación' })
  await again.getByLabel('Buscar trabajador').fill(workerName)
  await expect(again.getByRole('option', { name: workerName })).toBeAttached()
  await again.getByLabel('Trabajador', { exact: true }).selectOption({ label: workerName })
  await again.getByLabel('Desde').fill(today)
  await again.getByLabel('Hasta').fill(serviceDay)
  await again.getByRole('button', { name: 'Calcular borrador' }).click()
  await expect(again.getByText('No hay servicios realizados sin liquidar en ese periodo.')).toBeVisible()
})
