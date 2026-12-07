import { expect, test, type APIRequestContext } from '@playwright/test'

/**
 * Facturación por tiempo trabajado y km: un servicio de 2 h reales con 10 km se cobra con la tarifa general
 * (24,20 €/h de lunes a viernes, 31,19 €/h sábados y domingos, 0,50 €/km); el detalle del cálculo se ve en la
 * ficha del servicio; el cobro al cliente se registra en dos pagos y pasa por «Cobros pendientes» e «Informes».
 */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

function dni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

/** Día, hora y día de la semana de Madrid dentro de {@code minutes} minutos (negativo = hace). */
function madrid(minutes: number): { day: string; time: string; weekend: boolean } {
  const at = new Date(Date.now() + minutes * 60_000)
  const s = new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
  }).format(at)
  const weekday = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/Madrid', weekday: 'short' }).format(at)
  const [day, time] = s.split(' ')
  return { day, time, weekend: weekday === 'Sat' || weekday === 'Sun' }
}

const eur = (v: number) => new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' }).format(v)

async function seed(request: APIRequestContext, tag: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const clientName = `Familia Cobro ${tag}`
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: clientName } })).json()
  const r = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: `Rosa Cobro ${tag}`, address: 'Calle Mayor 1', postalCode: '28013', city: 'Madrid' },
  })).json()
  const worker = await (await request.post('/api/v1/workers', { headers, data: { fullName: `Marta Cobro ${tag}`, taxId: dni() } })).json()
  const start = madrid(5)
  const end = madrid(125)
  const service = await (await request.post('/api/v1/services', {
    headers, data: { careRecipientId: r.recipients[0].id, serviceTypeId: typeId, date: start.day, startTime: start.time, endTime: end.time },
  })).json()
  expect((await request.post(`/api/v1/services/${service.id}/assign`, { headers, data: { workerId: worker.id } })).status()).toBe(200)
  // Horas reales: 2 h que acabaron hace 1 h, con 10 km durante el servicio (acompañamiento al médico)
  const realStart = madrid(-180)
  const realEnd = madrid(-60)
  const done = await request.put(`/api/v1/services/${service.id}/execution`, {
    headers, data: { date: realStart.day, startTime: realStart.time, endTime: realEnd.time, serviceKm: 10, reason: 'Parte en papel' },
  })
  expect(done.status(), await done.text()).toBe(200)
  for (const m of await (await request.get(`/api/v1/mileage?serviceId=${service.id}`, { headers })).json()) {
    if (m.kind === 'SERVICIO') {
      const ok = await request.put(`/api/v1/mileage/${m.id}/authorized`, { headers, data: { km: 10, reason: 'Revisado', version: m.version } })
      expect(ok.status()).toBe(200)
    }
  }
  return { headers, clientName, serviceId: service.id as string, day: realStart.day, weekend: realStart.weekend }
}

test('el servicio se cobra por horas y km, se cobra en dos pagos y aparece en los informes', async ({ page, request }, info) => {
  test.setTimeout(150_000)
  test.skip(Number(madrid(0).time.slice(0, 2)) < 4, 'De madrugada el servicio de prueba cruzaría la medianoche')
  const tag = `${info.project.name}-${Date.now()}`
  const data = await seed(request, tag)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/facturacion-${info.project.name}-${n}.png`, fullPage: true })
  const hourly = data.weekend ? 31.19 : 24.2
  const time = Math.round(2 * hourly * 100) / 100
  const total = Math.round((time + 5) * 100) / 100

  await page.goto('/login')
  await page.getByLabel('Correo electrónico').fill(ADMIN_EMAIL)
  await page.getByLabel('Contraseña').fill(ADMIN_PASSWORD)
  await page.getByRole('button', { name: 'Entrar' }).click()
  await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible()

  // Detalle del cálculo en la ficha del servicio
  await page.goto(`/panel/servicios/${data.serviceId}`)
  const client = page.getByRole('group', { name: 'Cobro al cliente' })
  await expect(client).toContainText('Provisional')
  await expect(client).toContainText(`2 h × ${eur(hourly)}${data.weekend ? ' (fin de semana/festivo)' : ''}`)
  await expect(client).toContainText(`Coste del tiempo${eur(time)}`)
  await expect(client).toContainText('10 km × 0,50 €')
  await expect(client).toContainText('Coste del desplazamiento5,00 €')
  await expect(client).toContainText(`Total${eur(total)}`)
  await expect(page.getByRole('group', { name: 'Pago al trabajador' })).toBeVisible()
  await shot('1-ficha-servicio')

  // Cobro al cliente: borrador → aprobar → cobro parcial → pendientes → resto
  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Liquidaciones' }).click()
  await page.getByRole('button', { name: 'Nueva liquidación' }).click()
  const form = page.getByRole('form', { name: 'Nueva liquidación' })
  await form.getByLabel('Tipo').selectOption('CLIENTE')
  await form.getByLabel('Buscar cliente').fill(data.clientName)
  await expect(form.getByRole('option', { name: data.clientName })).toBeAttached()
  await form.getByLabel('Cliente', { exact: true }).selectOption({ label: data.clientName })
  await form.getByLabel('Desde').fill(data.day)
  await form.getByLabel('Hasta').fill(madrid(5).day)
  await form.getByRole('button', { name: 'Calcular borrador' }).click()
  await expect(page.getByLabel('Total')).toHaveText(`Total: ${eur(total)}`)
  await expect(page.getByRole('table', { name: 'Servicios liquidados' })).toContainText(`10 km × 0,50 € = 5,00 €`)
  await page.getByRole('button', { name: 'Aprobar' }).click()
  await expect(page.getByText('Aprobada: las cifras quedan fijadas.')).toBeVisible()

  await page.getByRole('button', { name: 'Registrar cobro' }).click()
  const pay = page.getByRole('form', { name: 'Registrar cobro' })
  await pay.getByLabel('Importe (€)').fill('20')
  await pay.getByLabel('Forma de pago').selectOption('BIZUM')
  await pay.getByLabel('Referencia (opcional)').fill(`Bizum ${tag}`)
  await pay.getByRole('button', { name: 'Registrar cobro' }).click()
  await expect(page.getByText('Cobro registrado.')).toBeVisible()
  const pending = Math.round((total - 20) * 100) / 100
  await expect(page.getByLabel('Pagos')).toHaveText(`Cobrado: 20,00 € · Pendiente: ${eur(pending)}`)
  await shot('2-cobro-parcial')

  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Cobros pendientes' }).click()
  const row = page.getByRole('table', { name: 'Cuentas por cobrar' }).getByRole('row').filter({ hasText: data.clientName })
  await expect(row).toContainText(eur(pending))
  await shot('3-cobros-pendientes')
  await row.getByRole('link', { name: data.clientName }).click()

  await page.getByRole('button', { name: 'Registrar cobro' }).click()
  await page.getByRole('form', { name: 'Registrar cobro' }).getByRole('button', { name: 'Registrar cobro' }).click()
  await expect(page.getByText('Pagada', { exact: true })).toBeVisible()
  await expect(page.getByRole('list', { name: 'Cobros recibidos' }).getByRole('listitem')).toHaveCount(2)

  // Informes: el servicio aparece con lo cobrado, lo pagado y la rentabilidad
  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Informes' }).click()
  await page.getByRole('tab', { name: 'Económico' }).click()
  await page.getByLabel('Desde').fill(data.day)
  await page.getByLabel('Hasta').fill(data.day)
  await page.getByRole('button', { name: 'Ver informe' }).click()
  const services = page.getByRole('table', { name: 'Rentabilidad por servicio' })
  await expect(services.getByRole('row').filter({ hasText: data.clientName })).toContainText(eur(total))
  await expect(page.getByLabel('Resumen del periodo')).toContainText('Km cobrados a clientes')
  await shot('4-informes')
})
