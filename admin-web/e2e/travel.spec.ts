import { expect, test, type APIRequestContext } from '@playwright/test'
import { goToSection, signIn, signOut } from './nav'

/**
 * Flujo completo de la trabajadora con GPS simulado en el navegador (Bilbao): servicio de fin abierto, aviso de
 * geolocalización, «Iniciar desplazamiento», movimiento, «He llegado», fichar entrada y «Finalizar servicio».
 * La oficina ve el desplazamiento, los km de control y los avisos.
 */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''
const WORKER_PASSWORD = 'prueba e2e segura 1'

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

const BILBAO = { latitude: 43.263, longitude: -2.935, accuracy: 8 }
/** Grados de longitud por cada 30 m en Bilbao. */
const LNG_30M = 30 / (111_320 * Math.cos((BILBAO.latitude * Math.PI) / 180))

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
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia Gps ${tag}` } })).json()
  const recipient = `Amama Gps ${tag}`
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
  const email = `e2e-gps-${tag}@pv.test`
  const worker = await (await request.post('/api/v1/workers', { headers, data: { fullName: `Ane Gps ${tag}`, taxId: dni(), email } })).json()
  await request.post(`/api/v1/workers/${worker.id}/access`, { headers, data: { password: WORKER_PASSWORD } })
  expect((await request.post(`/api/v1/services/${service.id}/assign`, { headers, data: { workerId: worker.id } })).status()).toBe(200)
  return { recipient, email, serviceId: service.id as string }
}

test('la trabajadora se desplaza con GPS, llega, ficha y finaliza; la oficina lo ve todo', async ({ page, request }, info) => {
  test.setTimeout(180_000)
  test.skip(madrid(0).date !== madrid(150).date, 'Cerca de medianoche el servicio cruzaría de día')
  const tag = `${info.project.name}-${Date.now()}`
  const data = await seed(request, tag)
  // Un error de JavaScript en cualquier pantalla hace fallar la prueba (así se detectó la página en blanco)
  const pageErrors: string[] = []
  page.on('pageerror', (e) => pageErrors.push(e.message))
  await page.context().grantPermissions(['geolocation'])
  await page.context().setGeolocation(BILBAO)

  // La trabajadora entra (y cambia la contraseña provisional, como haría ella)
  await signIn(page, data.email, WORKER_PASSWORD)
  const item = page.getByRole('listitem').filter({ hasText: data.recipient })
  await expect(item.getByText(/Recogida .* · fin abierto/)).toBeVisible()
  await expect(item.getByRole('link', { name: 'Cómo llegar (Google Maps)' })).toHaveAttribute('href', /google\.com\/maps\/dir/)

  // Aviso de geolocalización antes del primer uso
  await item.getByRole('button', { name: 'Iniciar desplazamiento' }).click()
  const notice = page.getByRole('dialog', { name: 'Uso de tu ubicación' })
  await expect(notice).toContainText('solo mientras te desplazas a un servicio')
  await notice.getByRole('button', { name: 'He leído el aviso y lo acepto' }).click()
  await expect(item.getByText(/En camino desde las/)).toBeVisible()

  // Se mueve hacia el este: 30 m cada 2 s (54 km/h), como en coche por la ciudad
  for (let i = 1; i <= 6; i++) {
    await page.waitForTimeout(2_000)
    await page.context().setGeolocation({ ...BILBAO, longitude: BILBAO.longitude + i * LNG_30M })
  }
  await page.waitForTimeout(1_500)
  await expect(item.getByText(/km recorridos por GPS/)).toBeVisible()

  await item.getByRole('button', { name: 'He llegado' }).click()
  await expect(item.getByText(/Has llegado a las/)).toBeVisible()
  await expect(page.getByText(/Llegada registrada a las .* Hemos avisado a la oficina/)).toBeVisible()

  // Empieza y finaliza el servicio
  await item.getByRole('button', { name: 'Fichar entrada' }).click()
  await expect(item.getByText(/En curso desde las/)).toBeVisible()
  await item.getByRole('button', { name: 'Finalizar servicio' }).click()
  await item.getByRole('button', { name: 'Sí, finalizar' }).click()
  await expect(item.getByText(/^Finalizado/)).toBeVisible()
  await expect(item.getByText(/^Desplazamiento:/)).toBeVisible()
  await signOut(page)

  // La oficina: detalle con el desplazamiento y avisos de llegada y finalización
  await signIn(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await page.goto(`/panel/servicios/${data.serviceId}`)
  const travel = page.getByRole('region', { name: 'Desplazamiento' }).or(page.locator('section', { hasText: 'Km por GPS' })).first()
  await expect(travel).toContainText('Km por GPS')
  await expect(travel).toContainText(/puntos fiables/)
  await expect(travel).toContainText('Se paga la distancia de la ruta')
  await expect(page.getByText(/fin abierto/).first()).toBeVisible()
  await goToSection(page, 'Inicio')
  await page.goto('/panel/avisos')
  await expect(page.getByText('Llegada al servicio').first()).toBeVisible()
  await expect(page.getByText('Servicio finalizado').first()).toBeVisible()
  expect(pageErrors).toEqual([])
})
