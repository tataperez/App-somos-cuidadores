import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

/** Liquidación del trabajador de un servicio: cálculo automático, importe modificado con motivo, confirmar y pagar. */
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
  return { workerName, clientName: client.fullName as string, today, serviceDay: date, serviceId: service.id as string }
}

test('la administración liquida un servicio: calcula, modifica con motivo, confirma y paga', async ({ page, request }, info) => {
  test.setTimeout(120_000)
  const tag = `${info.project.name}-${Date.now()}`
  const { workerName, serviceId } = await seed(request, tag)
  const errors: string[] = []
  page.on('pageerror', (e) => errors.push(e.message))

  await login(page)
  await page.goto(`/panel/servicios/${serviceId}`)
  const section = page.getByRole('region', { name: 'Liquidación del trabajador' })
  await expect(section).toContainText('Pendiente de liquidación')
  await expect(section).toContainText(workerName)
  // 1 h × 12 € (tarifa propia de la trabajadora)
  await expect(section).toContainText('Total calculado12,00 €')

  await section.getByRole('button', { name: 'Calcular automáticamente' }).click()
  await expect(section.getByText('Calculada', { exact: true })).toBeVisible()

  await section.getByRole('button', { name: 'Modificar importe' }).click()
  const form = section.getByRole('form', { name: 'Importe manual' })
  await form.getByLabel('Importe final a pagar (€)').fill('15')
  await form.getByLabel('Motivo u observaciones').fill('Esperó a la familia al terminar')
  await form.getByRole('button', { name: 'Guardar importe' }).click()
  await expect(section).toContainText('+3,00 € (modificación manual)')
  await expect(section).toContainText('Importe calculado12,00 €')
  await expect(section.getByLabel('Modificaciones del importe')).toContainText('Esperó a la familia al terminar')

  await section.getByRole('button', { name: 'Confirmar liquidación' }).click()
  await expect(section.getByText('Confirmada (pendiente de pago)')).toBeVisible()
  await section.getByRole('button', { name: 'Marcar como pagada' }).click()
  const pay = section.getByRole('form', { name: 'Registrar pago' })
  await pay.getByLabel('Referencia (opcional)').fill(`Transferencia ${tag}`)
  await pay.getByRole('button', { name: 'Marcar como pagada' }).click()
  await expect(section.getByText('Pagada', { exact: true })).toBeVisible()
  await expect(section.getByLabel('Pagos')).toContainText(`Transferencia ${tag}`)
  await page.screenshot({ path: `test-results/capturas/liquidacion-servicio-${info.project.name}.png`, fullPage: true })

  // En «Liquidaciones», los totales por trabajador reflejan lo pagado
  await page.goto('/panel/liquidaciones')
  const totals = page.getByRole('region', { name: 'Pagos a trabajadores' })
  await expect(totals.getByRole('row', { name: new RegExp(workerName) })).toContainText('15,00 €')
  expect(errors).toEqual([])
})
