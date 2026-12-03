import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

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

/** Prepara datos por la API (más rápido y estable que por la interfaz, que ya se prueba en otras E2E). */
async function seed(request: APIRequestContext, tag: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia E2E ${tag}` } })).json()
  await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: `Abuela E2E ${tag}`, address: 'Calle Prado 3', postalCode: '28014', city: 'Madrid' },
  })
  const workers = []
  for (const name of ['Primera', 'Segunda']) {
    const email = `e2e-${name.toLowerCase()}-${tag}@pv.test`
    const w = await (await request.post('/api/v1/workers', {
      headers, data: { fullName: `${name} E2E ${tag}`, taxId: dni(), email },
    })).json()
    await request.post(`/api/v1/workers/${w.id}/access`, { headers, data: { password: WORKER_PASSWORD } })
    workers.push({ name: `${name} E2E ${tag}`, email })
  }
  return workers
}

test('servicio propuesto a dos trabajadores: la primera que acepta se lo queda', async ({ page, request }, info) => {
  test.setTimeout(120_000) // cuatro inicios de sesión
  const tag = `${info.project.name}-${Date.now()}`
  const [first, second] = await seed(request, tag)
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase5-${info.project.name}-${n}.png`, fullPage: true })
  const tomorrow = new Date(Date.now() + 86_400_000).toISOString().slice(0, 10)

  // ---------------------------------------------------------------- la oficina crea y propone
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Servicios' }).click()
  await page.getByRole('button', { name: 'Nuevo servicio' }).click()
  const form = page.getByRole('form', { name: 'Nuevo servicio' })
  await form.getByLabel('Persona atendida').fill(`abuela e2e ${tag}`)
  await form.getByRole('button', { name: new RegExp(`Abuela E2E ${tag}`) }).click()
  await form.getByLabel('Tipo de servicio').selectOption({ label: 'Acompañamiento nocturno' })
  await form.getByLabel('Día').fill(tomorrow)
  await form.getByLabel('Desde').fill('22:00')
  await form.getByLabel('Hasta').fill('08:00')
  await expect(form.getByText('Termina al día siguiente')).toBeVisible()
  await form.getByLabel('Instrucciones para el trabajador').fill('La llave está en conserjería.')
  await form.getByRole('button', { name: 'Crear servicio' }).click()
  await expect(page.getByText('Servicio creado. Asígnalo o propónselo a trabajadores.')).toBeVisible()
  await expect(page.getByText('(termina al día siguiente)')).toBeVisible()

  await page.getByRole('button', { name: 'Ofrecer a trabajadores concretos' }).click()
  const picker = page.getByRole('group', { name: 'Elegir trabajadores' })
  await picker.getByRole('searchbox').fill(`E2E ${tag}`)
  await picker.getByRole('checkbox', { name: new RegExp(first.name) }).check()
  await picker.getByRole('checkbox', { name: new RegExp(second.name) }).check()
  await picker.getByRole('button', { name: 'Enviar propuesta' }).click()
  await expect(page.getByText(/Propuesta enviada/)).toBeVisible()
  await shot('1-propuesto')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // ---------------------------------------------------------------- la primera acepta
  await login(page, first.email, WORKER_PASSWORD)
  const offers = page.getByRole('list', { name: 'Servicios disponibles' })
  await expect(offers).toContainText(`Abuela E2E ${tag}`)
  await offers.getByRole('button', { name: 'Aceptar' }).click()
  await expect(page.getByText('Servicio aceptado: es tuyo y ya está en tu agenda.')).toBeVisible()
  await expect(page.getByText('La llave está en conserjería.')).toBeVisible()
  await shot('2-agenda-trabajadora')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // ---------------------------------------------------------------- a la segunda ya no le aparece
  await login(page, second.email, WORKER_PASSWORD)
  await expect(page.getByRole('heading', { name: 'Mi agenda' })).toBeVisible()
  // Puede tener otros servicios publicados a todos (otras E2E en paralelo), pero no este
  await expect(page.getByText(`Abuela E2E ${tag}`)).toHaveCount(0)
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // ---------------------------------------------------------------- la oficina lo ve asignado con historial
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible() // sesión iniciada antes de navegar
  await page.goto(`/panel/servicios?from=${tomorrow}&to=${tomorrow}`)
  await page.getByRole('link', { name: new RegExp(`Abuela E2E ${tag}`) }).click()
  await expect(page.getByLabel('Trabajador asignado')).toContainText(`Asignado a ${first.name}: aceptó el servicio el`)
  const history = page.getByRole('list', { name: 'Historial' })
  await expect(history).toContainText('Ofrecido a trabajadores')
  await expect(history).toContainText('Propuesta aceptada')
  await shot('3-servicio-asignado')
})
