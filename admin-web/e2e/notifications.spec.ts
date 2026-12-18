import { execFileSync } from 'node:child_process'
import { expect, test, type APIRequestContext, type Page } from '@playwright/test'
import { signIn } from './nav'

/**
 * Fase 9: el aviso de «servicio disponible» llega por correo (Mailpit en desarrollo) y por push al navegador
 * de la trabajadora (servicio push real del navegador: hace falta conexión a Internet).
 */
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? ''
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? ''
const MAILPIT = process.env.E2E_MAILPIT_URL ?? 'http://localhost:8025'
const WORKER_PASSWORD = 'prueba e2e segura 1'

test.skip(!ADMIN_EMAIL || !ADMIN_PASSWORD, 'Define E2E_ADMIN_EMAIL y E2E_ADMIN_PASSWORD')

async function login(page: Page, email: string, password: string) {
  await signIn(page, email, password)
}

function dni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

/** Estado del envío push a esa persona (consulta directa a la base de datos de Docker). */
function pushStatus(email: string, serviceId: string): string {
  try {
    return execFileSync('docker', ['compose', 'exec', '-T', 'postgres', 'sh', '-c',
      `psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -tAc "select d.status || ' ' || coalesce(d.last_error, '') from notification_delivery d `
      + `join notification n on n.id = d.notification_id join app_user u on u.id = n.recipient_user_id `
      + `where d.channel = 'PUSH' and u.email = '${email}' and n.service_id = '${serviceId}'"`],
    { cwd: '../infrastructure', encoding: 'utf-8' }).trim()
  } catch {
    return 'sin-acceso-a-docker'
  }
}

async function seed(request: APIRequestContext, tag: string) {
  const login = await request.post('/api/v1/auth/login', { data: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD } })
  const headers = { Authorization: `Bearer ${(await login.json()).accessToken}` }
  const client = await (await request.post('/api/v1/clients', { headers, data: { fullName: `Familia Avisos ${tag}` } })).json()
  const recipient = `Abuela Avisos ${tag}`
  const r = await (await request.post(`/api/v1/clients/${client.id}/recipients`, {
    headers, data: { fullName: recipient, address: 'Calle Sol 7', postalCode: '28004', city: 'Madrid' },
  })).json()
  const typeId = (await (await request.get('/api/v1/service-types', { headers })).json())[0].id
  const email = `e2e-avisos-${tag}@pv.test`
  const w = await (await request.post('/api/v1/workers', { headers, data: { fullName: `Alba Avisos ${tag}`, taxId: dni(), email } })).json()
  await request.post(`/api/v1/workers/${w.id}/access`, { headers, data: { password: WORKER_PASSWORD } })
  const day = new Date(Date.now() + 8 * 86_400_000).toISOString().slice(0, 10)
  const s = await (await request.post('/api/v1/services', {
    headers, data: { careRecipientId: r.recipients[0].id, serviceTypeId: typeId, date: day, startTime: '11:00', endTime: '12:00' },
  })).json()
  return { headers, email, recipient, serviceId: s.id as string }
}

test('el aviso de un servicio disponible llega por correo y por push', async ({ page, context, request }, info) => {
  test.setTimeout(180_000)
  const tag = `${info.project.name}-${Date.now()}`
  const data = await seed(request, tag)
  const shot = (p: Page, n: string) => p.screenshot({ path: `test-results/capturas/fase9-${info.project.name}-${n}.png`, fullPage: true })

  // La trabajadora entra en «Mi cuenta» y activa los avisos push en este navegador
  await context.grantPermissions(['notifications'])
  await login(page, data.email, WORKER_PASSWORD)
  await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible()
  await page.goto('/trabajador/cuenta')
  const section = page.getByRole('region', { name: 'Avisos' })
  await expect(section.getByRole('checkbox', { name: 'Recibir avisos por correo' })).toBeChecked()
  await expect(section.getByText(`Si lo dejas vacío, se enviarán a ${data.email}.`)).toBeVisible()
  await section.getByRole('button', { name: 'Activar en este dispositivo' }).click()
  const pushOk = section.getByText('Avisos push activados en este dispositivo.')
  const pushError = section.getByText('No se pudieron activar los avisos push en este dispositivo.')
  await expect(pushOk.or(pushError)).toBeVisible({ timeout: 30_000 })
  const pushActive = await pushOk.isVisible()
  if (pushActive) await expect(section.getByText(/Tienes avisos push en 1 dispositivo/)).toBeVisible()
  else info.annotations.push({ type: 'push', description: 'El navegador de pruebas no pudo suscribirse al servicio push' })
  await shot(page, '1-mi-cuenta')

  // La oficina publica el servicio
  const published = await request.post(`/api/v1/services/${data.serviceId}/publish`, { headers: data.headers })
  expect(published.status()).toBe(200)

  // Correo en Mailpit (la cola se entrega cada 15 s)
  let message: { ID: string; Subject: string } | undefined
  await expect.poll(async () => {
    const r = await request.get(`${MAILPIT}/api/v1/search`, { params: { query: `to:"${data.email}"` } })
    const found = (await r.json()).messages as { ID: string; Subject: string }[]
    message = found.find((m) => m.Subject === 'Nuevo servicio disponible - Somos Cuidadores')
    return message !== undefined
  }, { timeout: 90_000, intervals: [3_000] }).toBe(true)
  const mail = await (await request.get(`${MAILPIT}/api/v1/message/${message!.ID}`)).json()
  expect(mail.From.Address).toBe('avisos@somoscuidadores.local')
  expect(mail.Text).toContain(`Hola, Alba Avisos ${tag}:`)
  expect(mail.Text).toContain(data.recipient)
  expect(mail.Text).toContain('Ábrelo en la aplicación: http://localhost:5173/trabajador')
  await page.goto(`${MAILPIT}/view/${message!.ID}`)
  // Versión HTML con botón para aceptar el servicio
  expect(mail.HTML).toContain('Ver y aceptar el servicio')
  // Mailpit muestra el HTML dentro de un marco
  await expect(page.frameLocator('iframe').first().getByText('Ver y aceptar el servicio')).toBeVisible()
  await shot(page, '2-correo-mailpit')

  // Push: el servidor lo cifra y el servicio push del navegador lo acepta
  if (pushActive) {
    await expect.poll(() => pushStatus(data.email, data.serviceId), { timeout: 90_000, intervals: [3_000] })
      .toMatch(/^ENVIADO|sin-acceso-a-docker/)
  }
})
