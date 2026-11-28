import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''
const WORKER_PASSWORD = 'contraseña de prueba 1'

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

async function login(page: Page, email: string, password: string, heading: RegExp) {
  await page.goto('/login')
  await page.getByLabel('Correo electrónico').fill(email)
  await page.getByLabel('Contraseña').fill(password)
  await page.getByRole('button', { name: 'Entrar' }).click()
  await expect(page.getByRole('heading', { name: heading })).toBeVisible()
}

function dni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

/** Día y hora de Madrid dentro de {@code minutes} minutos: ["2026-11-28", "17:35"]. */
function madrid(minutes: number): [string, string] {
  const s = new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Europe/Madrid', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit',
  }).format(new Date(Date.now() + minutes * 60_000))
  const [day, time] = s.split(' ')
  return [day, time]
}

/**
 * Por la API: una trabajadora con acceso y dos servicios suyos que empiezan en breve, en dos casas distintas
 * (con 30 min entre ellos, el margen fijo cuando no hay proveedor de mapas).
 */
async function seed(request: APIRequestContext, tag: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const recipient = async (name: string, address: string) => {
    const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia ${name} ${tag}` } })).json()
    const c = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
      headers, data: { fullName: `${name} ${tag}`, address, postalCode: '28013', city: 'Madrid' },
    })).json()
    return c.recipients[0].id as string
  }
  const homeA = await recipient('Dolores Km', 'Calle Mayor 10')
  const homeB = await recipient('Luis Km', 'Calle Atocha 50')
  const email = `km-${tag.toLowerCase()}@pv.test`
  const worker = await (await request.post('/api/v1/workers', {
    headers, data: { fullName: `Ana Km ${tag}`, taxId: dni(), email },
  })).json()
  await request.post(`/api/v1/workers/${worker.id}/access`, { headers, data: { password: WORKER_PASSWORD } })
  const assigned = async (recipientId: string, fromMin: number, toMin: number) => {
    const [date, startTime] = madrid(fromMin)
    const [, endTime] = madrid(toMin)
    const s = await (await request.post('/api/v1/services', {
      headers, data: { careRecipientId: recipientId, serviceTypeId: typeId, date, startTime, endTime },
    })).json()
    const r = await request.post(`/api/v1/services/${s.id}/assign`, { headers, data: { workerId: worker.id } })
    expect(r.status()).toBe(200)
    return s.id as string
  }
  const first = await assigned(homeA, 5, 15)
  const second = await assigned(homeB, 50, 60)
  return { email, first, second }
}

test('la trabajadora ficha dos servicios y la oficina introduce a mano los km del desplazamiento', async ({ page, request }, info) => {
  test.skip(madrid(0)[0] !== madrid(65)[0], 'Cerca de medianoche: los dos servicios caerían en días distintos')
  const tag = `${info.project.name}-${Date.now()}`
  const { email, first, second } = await seed(request, tag)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase7-${info.project.name}-${n}.png`, fullPage: true })

  // --- La trabajadora ficha desde su agenda
  await login(page, email, WORKER_PASSWORD, /^Hola, /)
  const firstItem = page.getByRole('listitem').filter({ hasText: `Dolores Km ${tag}` })
  await firstItem.getByRole('button', { name: 'Fichar entrada' }).click()
  await expect(firstItem.getByText(/En curso desde las/)).toBeVisible()
  await shot('1-en-curso')
  await firstItem.getByRole('button', { name: 'Fichar salida' }).click()
  await firstItem.getByRole('button', { name: 'Confirmar salida' }).click()
  await expect(firstItem.getByText(/^Realizado/)).toBeVisible()

  const secondItem = page.getByRole('listitem').filter({ hasText: `Luis Km ${tag}` })
  await secondItem.getByRole('button', { name: 'Fichar entrada' }).click()
  await secondItem.getByRole('button', { name: 'Fichar salida' }).click()
  await secondItem.getByLabel('Km con la persona (opcional)').fill('8,5')
  await secondItem.getByLabel('Nota (opcional)').fill('Acompañamiento a la farmacia')
  await secondItem.getByRole('button', { name: 'Confirmar salida' }).click()
  await expect(secondItem.getByText(/^Realizado/)).toBeVisible()
  await shot('2-realizados')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(page.getByRole('button', { name: 'Entrar' })).toBeVisible()

  // --- La administración revisa los km: sin proveedor de mapas, el desplazamiento queda por revisar
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD, /^Hola, /)
  await expect(page.getByRole('link', { name: /Km por revisar/ })).toBeVisible()
  await page.goto(`/panel/servicios/${second}`)
  await expect(page.getByText('Entrada fichada por el trabajador · salida fichada por el trabajador')).toBeVisible()
  const travel = page.getByRole('listitem', { name: 'Desplazamiento desde el servicio anterior' })
  await expect(travel).toContainText('Calle Mayor 10')
  await expect(travel).toContainText('Sin proveedor de mapas configurado')
  const during = page.getByRole('listitem', { name: 'Km durante el servicio' })
  await expect(during).toContainText('8,5 km')
  await expect(during).toContainText('Se cobran')
  await shot('3-servicio-km-pendientes')

  await travel.getByRole('button', { name: 'Introducir km' }).click()
  await travel.getByLabel('Km', { exact: true }).fill('3,2')
  await travel.getByLabel('Motivo').fill('Según el cuentakilómetros')
  await travel.getByRole('button', { name: 'Guardar km' }).click()
  await expect(travel.getByText('Autorizado', { exact: true })).toBeVisible()
  await expect(travel).toContainText('Motivo: Según el cuentakilómetros')

  await during.getByRole('button', { name: 'Introducir km' }).click()
  await during.getByLabel('Motivo').fill('Ticket de la farmacia')
  await during.getByRole('button', { name: 'Guardar km' }).click() // propone los 8,5 declarados
  await expect(during.getByText('Autorizado', { exact: true })).toBeVisible()
  await shot('4-km-autorizados')

  // El historial recoge el fichaje
  const history = page.getByRole('list', { name: 'Historial' })
  await expect(history).toContainText('Salida fichada')
  await expect(history).toContainText('Acompañamiento a la farmacia')

  // En la revisión de km ya no quedan pendientes de este servicio
  await page.goto('/panel/kilometros')
  await expect(page.getByLabel('Estado')).toHaveValue('PENDIENTE')
  await expect(page.getByRole('link', { name: new RegExp(`Luis Km ${tag}`) })).toHaveCount(0)
  expect(first).toBeTruthy()
})
