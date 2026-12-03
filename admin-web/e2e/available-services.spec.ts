import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

/**
 * Asignación exclusiva de servicios: la oficina publica, todos los disponibles reciben aviso,
 * el primero que acepta se lo queda y los demás se enteran de que ya no está disponible.
 */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''
const WORKER_PASSWORD = 'prueba e2e segura 1'

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

async function login(page: Page, email: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('Correo electrónico').fill(email)
  await page.getByLabel('Contraseña').fill(password)
  await page.getByRole('button', { name: 'Entrar' }).click()
}

function dni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

async function token(request: APIRequestContext, email: string, password: string) {
  const r = await request.post('/api/v1/auth/login', { data: { email, password } })
  expect(r.status()).toBe(200)
  return { Authorization: `Bearer ${(await r.json()).accessToken}` }
}

/** Datos por la API: una persona atendida, dos trabajadoras con acceso y dos servicios sin asignar. */
async function seed(request: APIRequestContext, tag: string) {
  const headers = await token(request, ADMIN_EMAIL, ADMIN_PASSWORD)
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia Disp ${tag}` } })).json()
  const recipient = `Abuela Disp ${tag}`
  const withRecipient = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: recipient, address: 'Calle Prado 3', postalCode: '28014', city: 'Madrid' },
  })).json()
  const recipientId = withRecipient.recipients[0].id
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const day = new Date(Date.now() + 6 * 86_400_000).toISOString().slice(0, 10)
  const service = async (startTime: string, endTime: string) => {
    const r = await request.post('/api/v1/services', {
      headers, data: { careRecipientId: recipientId, serviceTypeId: typeId, date: day, startTime, endTime },
    })
    expect(r.status()).toBe(201)
    return (await r.json()).id as string
  }
  const workers = []
  for (const name of ['Alba', 'Bruno']) {
    const email = `e2e-disp-${name.toLowerCase()}-${tag}@pv.test`
    const fullName = `${name} Disp ${tag}`
    const w = await (await request.post('/api/v1/workers', { headers, data: { fullName, taxId: dni(), email } })).json()
    await request.post(`/api/v1/workers/${w.id}/access`, { headers, data: { password: WORKER_PASSWORD } })
    workers.push({ name: fullName, email })
  }
  return { headers, recipient, workers, ui: await service('07:00', '08:00'), race: await service('15:00', '16:00') }
}

test('publicar, aceptar en exclusiva, avisar a los demás y consultar', async ({ page, browser, request }, info) => {
  test.setTimeout(180_000) // cuatro inicios de sesión y dos navegadores
  const tag = `${info.project.name}-${Date.now()}`
  const data = await seed(request, tag)
  const [alba, bruno] = data.workers
  const shot = (p: Page, n: string) => p.screenshot({ path: `test-results/capturas/disponibles-${info.project.name}-${n}.png`, fullPage: true })

  // -------------------------------------------- Escenario 1: la oficina publica a todos los disponibles
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible()
  await page.goto(`/panel/servicios/${data.ui}`)
  await page.getByRole('button', { name: 'Publicar a todos los disponibles' }).click()
  await expect(page.getByText(/los trabajadores disponibles han recibido un aviso/)).toBeVisible()
  await expect(page.getByText(/Disponible: ofrecido a \d+ trabajadores/)).toBeVisible()
  // En la base de desarrollo hay más trabajadores (la ficha muestra 5 nombres): se comprueban por la API
  const published = await (await request.get(`/api/v1/services/${data.ui}`, { headers: data.headers })).json()
  const offeredTo = published.assignments.filter((x: { status: string }) => x.status === 'PROPUESTA')
    .map((x: { workerName: string }) => x.workerName)
  expect(offeredTo).toEqual(expect.arrayContaining([alba.name, bruno.name]))
  await shot(page, '1-publicado')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // Bruno abre su agenda en otro navegador y ve el servicio disponible (todavía sin aceptar)
  const brunoCtx = await browser.newContext({ ...info.project.use })
  const brunoPage = await brunoCtx.newPage()
  await login(brunoPage, bruno.email, WORKER_PASSWORD)
  const brunoOffers = brunoPage.getByRole('list', { name: 'Servicios disponibles' })
  const brunoItem = brunoOffers.getByRole('listitem').filter({ hasText: data.recipient }).filter({ hasText: '07:00' })
  await expect(brunoItem).toBeVisible()
  await expect(brunoPage.getByRole('link', { name: /Avisos: \d+ sin leer/ })).toBeVisible()

  // -------------------------------------------- Escenario 2: Alba recibe el aviso y acepta
  await login(page, alba.email, WORKER_PASSWORD)
  await expect(page.getByRole('link', { name: /Avisos: \d+ sin leer/ })).toBeVisible()
  const albaItem = page.getByRole('list', { name: 'Servicios disponibles' })
    .getByRole('listitem').filter({ hasText: data.recipient }).filter({ hasText: '07:00' })
  await albaItem.getByRole('button', { name: 'Aceptar' }).click()
  await expect(page.getByText('Servicio aceptado: es tuyo y ya está en tu agenda.')).toBeVisible()
  await page.getByRole('link', { name: /Avisos/ }).click()
  const albaNotices = page.getByRole('list', { name: 'Avisos' })
  await expect(albaNotices).toContainText('Servicio confirmado')
  await expect(albaNotices).toContainText('Servicio disponible')
  await shot(page, '2-alba-confirmado')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // -------------------------------------------- Escenario 3: Bruno intenta aceptar después y se le informa
  await brunoItem.getByRole('button', { name: 'Aceptar' }).click()
  await expect(brunoPage.getByText('El servicio ya fue asignado a otra persona o ya no está disponible.')).toBeVisible()
  await expect(brunoItem).toHaveCount(0)
  await shot(brunoPage, '3-bruno-rechazado')

  // -------------------------------------------- Escenario 5: Bruno tiene el aviso de que ya no está disponible
  await brunoPage.getByRole('link', { name: /Avisos/ }).click()
  await expect(brunoPage.getByRole('list', { name: 'Avisos' })).toContainText('Servicio ya no disponible')
  await expect(brunoPage.getByRole('list', { name: 'Avisos' })).toContainText('ya fue asignado a otra persona')
  await shot(brunoPage, '5-bruno-avisos')
  await brunoCtx.close()

  // -------------------------------------------- Escenario 6: la oficina ve el aviso, quién, cuándo y el estado
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await page.getByRole('link', { name: /Avisos: \d+ sin leer/ }).click()
  await page.getByRole('list', { name: 'Avisos' }).getByRole('button', { name: new RegExp(`${alba.name} ha aceptado un servicio`) }).first().click()
  await expect(page).toHaveURL(new RegExp(`/panel/servicios/${data.ui}$`))
  await expect(page.getByLabel('Trabajador asignado'))
    .toContainText(new RegExp(`Asignado a ${alba.name}: aceptó el servicio el \\d{1,2}/\\d{1,2}/\\d{2}, \\d{1,2}:\\d{2}\\.`))
  await expect(page.getByText('Asignado', { exact: true }).first()).toBeVisible()
  await shot(page, '6-oficina-asignado')

  // -------------------------------------------- Escenario 4: dos aceptan a la vez y solo una lo consigue
  const publish = await request.post(`/api/v1/services/${data.race}/publish`, { headers: data.headers })
  expect(publish.status()).toBe(200)
  const accept = async (email: string) => {
    const headers = await token(request, email, WORKER_PASSWORD)
    const offers: { serviceId: string; assignmentId: string }[] = await (await request.get('/api/v1/workers/me/offers', { headers })).json()
    const mine = offers.find((o) => o.serviceId === data.race)
    expect(mine).toBeDefined()
    return { headers, id: mine!.assignmentId }
  }
  const [a, b] = await Promise.all([accept(alba.email), accept(bruno.email)])
  const results = await Promise.all([a, b].map((x) =>
    request.post(`/api/v1/workers/me/offers/${x.id}/accept`, { headers: x.headers, data: {} })))
  expect(results.map((r) => r.status()).sort()).toEqual([200, 409])
  const race = await (await request.get(`/api/v1/services/${data.race}`, { headers: data.headers })).json()
  expect(race.status).toBe('ASIGNADO')
  expect(race.assignments.filter((x: { status: string }) => x.status === 'ACTIVA')).toHaveLength(1)
})
