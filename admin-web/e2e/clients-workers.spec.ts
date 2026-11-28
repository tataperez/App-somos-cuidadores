import { expect, test, type Page } from '@playwright/test'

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

function validDni(): string {
  const n = Math.floor(Math.random() * 90_000_000) + 10_000_000
  return `${n}${'TRWAGMYFPDXBNJZSQVHLCKE'[n % 23]}`
}

function isoDate(daysFromToday: number): string {
  const d = new Date()
  d.setDate(d.getDate() + daysFromToday)
  return d.toISOString().slice(0, 10)
}

test('ciclo completo: cliente con persona atendida, trabajador con acceso y ausencia aprobada', async ({ page }, info) => {
  const tag = `${info.project.name}-${Date.now()}`
  const shot = (n: string) => page.screenshot({ path: `test-results/capturas/fase4-${info.project.name}-${n}.png`, fullPage: true })
  const nav = () => page.getByRole('navigation', { name: 'Principal' })

  // ---------------------------------------------------------------- cliente
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await nav().getByRole('link', { name: 'Clientes' }).click()
  await page.getByRole('button', { name: 'Nuevo cliente' }).click()
  const clientForm = page.getByRole('form', { name: 'Nuevo cliente' })
  await clientForm.getByLabel('Nombre completo o razón social').fill(`Inés Muñoz E2E ${tag}`)
  await clientForm.getByLabel('DNI / NIE / CIF').fill('12345678A') // letra incorrecta
  await clientForm.getByRole('button', { name: 'Crear cliente' }).click()
  await expect(clientForm.getByText(/no es válido/)).toBeVisible()
  await clientForm.getByLabel('DNI / NIE / CIF').fill('')
  await clientForm.getByLabel('Teléfono').fill('600 123 456')
  await clientForm.getByLabel('Dirección de facturación').fill('Calle Alcalá 100, Madrid')
  await clientForm.getByRole('button', { name: 'Crear cliente' }).click()
  await expect(page.getByText('Cliente creado. Añade ahora la persona atendida.')).toBeVisible()

  await page.getByRole('button', { name: 'Añadir persona atendida' }).click()
  const rf = page.getByRole('form', { name: 'Persona atendida' })
  await rf.getByLabel('Nombre completo').fill(`Rosario Muñoz E2E ${tag}`)
  await rf.getByLabel('Fecha de nacimiento').fill('1940-03-15')
  await rf.getByLabel('Dirección donde se presta el servicio').fill('Calle Alcalá 100, 3ºA')
  await rf.getByLabel('Código postal').fill('28009')
  await rf.getByLabel('Localidad').fill('Madrid')
  await rf.getByLabel('Notas de cuidado').fill('Movilidad reducida; usa andador.')
  await rf.getByRole('button', { name: 'Añadir' }).click()
  await expect(page.getByText('Persona atendida añadida.')).toBeVisible()
  await expect(page.getByText(/Rosario Muñoz E2E/)).toBeVisible()
  await shot('1-cliente')

  // Búsqueda sin acentos por la persona atendida
  await nav().getByRole('link', { name: 'Clientes' }).click()
  await page.getByRole('searchbox', { name: 'Buscar' }).fill(`rosario munoz e2e ${tag}`)
  await expect(page.getByRole('list', { name: 'Lista de clientes' })).toContainText(`Inés Muñoz E2E ${tag}`)

  // ---------------------------------------------------------------- trabajador
  const workerEmail = `e2e-trab-${tag}@pv.test`
  await nav().getByRole('link', { name: 'Trabajadores' }).click()
  await page.getByRole('button', { name: 'Nuevo trabajador' }).click()
  const wf = page.getByRole('form', { name: 'Nuevo trabajador' })
  await wf.getByLabel('Nombre completo').fill(`Javier E2E ${tag}`)
  await wf.getByLabel('DNI / NIE').fill(validDni())
  await wf.getByLabel('Correo electrónico').fill(workerEmail)
  await wf.getByRole('button', { name: 'Crear trabajador' }).click()
  await expect(page.getByText('Trabajador creado.')).toBeVisible()

  await page.getByRole('heading', { name: 'Habilitaciones' }).locator('..').getByRole('button', { name: 'Añadir' }).click()
  const qf = page.getByRole('form', { name: 'Nueva habilitación' })
  await qf.getByLabel('Tipo').selectOption('PRIMEROS_AUXILIOS')
  await qf.getByLabel('Caduca el').fill(isoDate(15))
  await qf.getByRole('button', { name: 'Añadir' }).click()
  await expect(page.getByText('Caduca pronto')).toBeVisible()

  const availability = page.getByRole('heading', { name: 'Disponibilidad semanal' }).locator('xpath=ancestor::section')
  await availability.getByRole('button', { name: 'Editar' }).click()
  await availability.getByRole('button', { name: 'Añadir franja' }).click()
  await availability.getByRole('button', { name: 'Guardar disponibilidad' }).click()
  await expect(page.getByText('Disponibilidad guardada.')).toBeVisible()
  await expect(availability).toContainText('Lunes')

  await page.getByRole('button', { name: 'Dar acceso a la app' }).click()
  await page.getByRole('form', { name: 'Dar acceso' }).getByLabel('Contraseña inicial').fill(WORKER_PASSWORD)
  await page.getByRole('button', { name: 'Crear acceso' }).click()
  await expect(page.getByText(/Acceso creado/)).toBeVisible()
  await shot('2-trabajador')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // ---------------------------------------------------------------- el trabajador solicita una ausencia
  await login(page, workerEmail, WORKER_PASSWORD)
  await expect(page.getByRole('heading', { name: 'Mis ausencias' })).toBeVisible()
  await expect(page.getByText('Lunes')).toBeVisible()
  await page.getByRole('button', { name: 'Solicitar ausencia' }).click()
  const af = page.getByRole('form', { name: 'Solicitar ausencia' })
  await af.getByLabel('Desde').fill(isoDate(30))
  await af.getByLabel('Hasta (incluido)').fill(isoDate(34))
  await af.getByRole('button', { name: 'Enviar solicitud' }).click()
  await expect(page.getByText('Solicitud enviada. La oficina te confirmará si se aprueba.')).toBeVisible()
  await expect(page.getByText('Pendiente')).toBeVisible()
  await shot('3-zona-trabajador')
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // ---------------------------------------------------------------- la oficina la aprueba
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await nav().getByRole('link', { name: 'Ausencias' }).click()
  const item = page.getByRole('listitem').filter({ hasText: `Javier E2E ${tag}` })
  await item.getByRole('button', { name: 'Aprobar' }).click()
  await expect(page.getByText(`Aprobada: Javier E2E ${tag}.`)).toBeVisible()
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()

  // ---------------------------------------------------------------- el trabajador la ve aprobada (persistida)
  await login(page, workerEmail, WORKER_PASSWORD)
  await expect(page.getByText('Aprobada')).toBeVisible()
})
