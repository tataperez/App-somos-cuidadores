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

/** Datos por la API: una persona atendida, una trabajadora con un servicio asignado de 09:00 a 11:00 y otro servicio solapado. */
async function seed(request: APIRequestContext, tag: string, day: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia Conflicto ${tag}` } })).json()
  const withRecipient = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: `Abuelo Conflicto ${tag}`, address: 'Calle Mayor 10', postalCode: '28013', city: 'Madrid' },
  })).json()
  const recipientId = withRecipient.recipients[0].id
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const worker = await (await request.post('/api/v1/workers', {
    headers, data: { fullName: `Marta Conflicto ${tag}`, taxId: dni() },
  })).json()
  const create = async (from: string, to: string) => (await (await request.post('/api/v1/services', {
    headers, data: { careRecipientId: recipientId, serviceTypeId: typeId, date: day, startTime: from, endTime: to },
  })).json()).id as string
  const morning = await create('09:00', '11:00')
  await request.post(`/api/v1/services/${morning}/assign`, { headers, data: { workerId: worker.id } })
  const overlapping = await create('10:00', '12:00')
  return { headers, worker, morning, overlapping }
}

test('el selector bloquea a quien tiene otro servicio y una baja posterior aparece como conflicto', async ({ page, request }, info) => {
  const tag = `${info.project.name}-${Date.now()}`
  const day = new Date(Date.now() + 5 * 86_400_000).toISOString().slice(0, 10)
  const { headers, worker, morning, overlapping } = await seed(request, tag, day)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase6-${info.project.name}-${n}.png`, fullPage: true })

  await login(page)
  await page.goto(`/panel/servicios/${overlapping}`)
  await page.getByRole('button', { name: 'Asignar a un trabajador' }).click()
  const picker = page.getByRole('group', { name: 'Elegir trabajador' })
  await picker.getByRole('searchbox').fill(`Marta Conflicto ${tag}`)
  const marta = picker.getByRole('radio', { name: new RegExp(`Marta Conflicto ${tag}`) })
  await expect(marta).toBeDisabled()
  await expect(picker.getByText('Tiene otro servicio de 09:00 a 11:00', { exact: false })).toBeVisible()
  await shot('1-selector-bloqueado')

  // Se registra una baja que coincide con el servicio ya asignado
  await request.post(`/api/v1/workers/${worker.id}/absences`, {
    headers, data: { type: 'BAJA_MEDICA', startDate: day, endDate: day },
  })
  await page.goto('/panel/servicios/conflictos')
  const conflicts = page.getByRole('list', { name: 'Conflictos' })
  await expect(conflicts).toContainText(`Marta Conflicto ${tag}`)
  await expect(conflicts).toContainText('Está de ausencia (baja médica)')
  await shot('2-conflictos')

  // En el calendario de esa semana se ven los dos servicios
  await page.goto(`/panel/servicios?vista=semana&from=${day}`)
  const calendar = page.getByLabel('Calendario semanal')
  await expect(calendar.getByRole('link', { name: /09:00–11:00/ }).filter({ hasText: `Abuelo Conflicto ${tag}` })).toBeVisible()
  await expect(calendar.getByRole('link', { name: /10:00–12:00/ }).filter({ hasText: `Abuelo Conflicto ${tag}` })).toBeVisible()
  await shot('3-calendario')
  expect(morning).toBeTruthy()
})
