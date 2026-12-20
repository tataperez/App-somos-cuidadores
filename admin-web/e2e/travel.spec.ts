import { expect, test, type APIRequestContext } from '@playwright/test'
import { goToSection, signIn, signOut } from './nav'

/**
 * Flujo completo de la trabajadora: servicio de fin abierto, «Iniciar desplazamiento», «He llegado» (inicia el
 * servicio) y «Finalizar servicio». No se pide ni se envía la ubicación. La oficina ve las horas y los avisos.
 */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''
const WORKER_PASSWORD = 'prueba e2e segura 1'

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

function madrid(minutesAhead: number) {
  const parts = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit',
    day: '2-digit', hour: '2-digit', minute: '2-digit' }).format(new Date(Date.now() + minutesAhead * 60_000)).split(' ')
  return { date: parts[0], time: parts[1] }
}

function dni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

async function seed(request: APIRequestContext, tag: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia Viaje ${tag}` } })).json()
  const recipient = `Amama Viaje ${tag}`
  const withRecipient = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: recipient, address: 'Gran Vía 1', postalCode: '48001', city: 'Bilbao' },
  })).json()
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const at = madrid(30)
  // Fin abierto: solo la hora de recogida (2 h estimadas para planificar)
  const created = await request.post('/api/v1/services', { headers, data: {
    careRecipientId: withRecipient.recipients[0].id, serviceTypeId: typeId, date: at.date, startTime: at.time } })
  expect(created.status()).toBe(201)
  const service = await created.json()
  expect(service.endOpen).toBe(true)
  expect(service.address).toContain('48001 Bilbao, Bizkaia')
  const email = `e2e-viaje-${tag}@pv.test`
  const worker = await (await request.post('/api/v1/workers', { headers, data: { fullName: `Ane Viaje ${tag}`, taxId: dni(), email } })).json()
  // Tarifa propia: 24,20 €/h y 0,50 €/km
  expect((await request.post('/api/v1/rates', { headers, data: { party: 'TRABAJADOR', partyId: worker.id, hourlyAmount: 24.2,
    perKmAmount: 0.5, validFrom: '2026-01-01' } })).status()).toBe(201)
  await request.post(`/api/v1/workers/${worker.id}/access`, { headers, data: { password: WORKER_PASSWORD } })
  expect((await request.post(`/api/v1/services/${service.id}/assign`, { headers, data: { workerId: worker.id } })).status()).toBe(200)
  return { recipient, email, serviceId: service.id as string }
}

test('la trabajadora se desplaza, llega, ficha y finaliza; la oficina lo ve todo', async ({ page, request }, info) => {
  test.setTimeout(180_000)
  test.skip(madrid(0).date !== madrid(150).date, 'Cerca de medianoche el servicio cruzaría de día')
  const tag = `${info.project.name}-${Date.now()}`
  const data = await seed(request, tag)
  // Un error de JavaScript en cualquier pantalla hace fallar la prueba (así se detectó la página en blanco)
  const pageErrors: string[] = []
  page.on('pageerror', (e) => pageErrors.push(e.message))
  const bodies: string[] = []
  page.on('request', (r) => { if (r.url().includes('/travel/')) bodies.push(r.postData() ?? '') })

  // La trabajadora entra (y cambia la contraseña provisional, como haría ella)
  await signIn(page, data.email, WORKER_PASSWORD)
  const item = page.getByRole('listitem').filter({ hasText: data.recipient })
  await expect(item.getByText(/Recogida .* · fin abierto/)).toBeVisible()
  await expect(item.getByRole('link', { name: 'Cómo llegar (Google Maps)' })).toHaveAttribute('href', /google\.com\/maps\/dir/)

  await item.getByRole('button', { name: 'Iniciar desplazamiento' }).click()
  await expect(item.getByText(/En camino desde las/)).toBeVisible()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.getByText(/GPS|ubicación/)).toHaveCount(0)

  // «He llegado» registra la llegada e inicia el servicio en el mismo toque
  await item.getByRole('button', { name: 'He llegado: iniciar servicio' }).click()
  await expect(item.getByText(/En curso desde las/)).toBeVisible()
  await expect(page.getByText(/Llegada registrada\. Servicio iniciado a las/)).toBeVisible()
  expect(bodies).toHaveLength(2)
  expect(bodies.join()).not.toMatch(/lat|lng/)
  await item.getByRole('button', { name: 'Finalizar servicio' }).click()
  await item.getByLabel('Km con la persona (opcional)').fill('12,5')
  await item.getByRole('button', { name: 'Sí, finalizar' }).click()
  await expect(item.getByText(/^Finalizado/)).toBeVisible()
  await expect(item.getByText(/^Desplazamiento:/)).toBeVisible()
  await signOut(page)

  // La oficina: detalle con el desplazamiento y avisos de llegada y finalización
  await signIn(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await page.goto(`/panel/servicios/${data.serviceId}`)
  await expect(page.getByText(/de desplazamiento/).first()).toBeVisible()
  await expect(page.getByText(/GPS/)).toHaveCount(0)
  await expect(page.getByText(/fin abierto/).first()).toBeVisible()
  // Los km que puso la trabajadora al finalizar llegan a la oficina; al autorizarlos entran en el cálculo del pago
  const during = page.getByRole('listitem', { name: 'Km durante el servicio' })
  await expect(during).toContainText('12,5 km')
  await during.getByRole('button', { name: 'Introducir km' }).click()
  await during.getByLabel('Motivo').fill('Conforme con lo declarado')
  await during.getByRole('button', { name: 'Guardar km' }).click()
  await expect(during.getByText('Autorizado', { exact: true })).toBeVisible()
  await page.reload()
  const settlement = page.getByRole('region', { name: 'Liquidación del trabajador' })
  await expect(settlement).toContainText(/12,5\skm × 0,50\s€ = 6,25\s€/)
  await settlement.getByRole('button', { name: 'Calcular automáticamente' }).click()
  await expect(settlement.getByText('Calculada', { exact: true })).toBeVisible()
  await expect(settlement).toContainText(/6,25\s€/)
  await goToSection(page, 'Inicio')
  await page.goto('/panel/avisos')
  await expect(page.getByText('Llegada al servicio').first()).toBeVisible()
  await expect(page.getByText('Servicio finalizado').first()).toBeVisible()
  // El aviso se elimina a mano y no vuelve al recargar
  const arrival = page.getByRole('listitem').filter({ hasText: 'Llegada al servicio' }).filter({ hasText: data.recipient })
  await expect(arrival).toHaveCount(1)
  await arrival.getByRole('button', { name: /^Eliminar aviso/ }).click()
  await expect(arrival).toHaveCount(0)
  await page.screenshot({ path: `test-results/capturas/avisos-eliminar-${info.project.name}.png` })
  await page.reload()
  await expect(page.getByText('Servicio finalizado').first()).toBeVisible()
  await expect(arrival).toHaveCount(0)
  expect(pageErrors).toEqual([])
})
