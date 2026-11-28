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

test('credenciales incorrectas muestran un error sin revelar si el correo existe', async ({ page }) => {
  await login(page, ADMIN_EMAIL, 'contraseña equivocada')
  await expect(page.getByRole('alert')).toContainText('Correo o contraseña incorrectos')
  await expect(page).toHaveURL(/\/login$/)
})

test('administración crea un trabajador; el trabajador entra a su agenda y no puede ver el panel', async ({ page }, info) => {
  const workerEmail = `e2e-${info.project.name}-${Date.now()}@pv.test`

  // --- Administración
  await login(page, ADMIN_EMAIL, ADMIN_PASSWORD)
  await expect(page.getByRole('heading', { name: /^Hola, / })).toBeVisible()
  await expect(page.getByText('Conectado')).toBeVisible()
  await page.screenshot({ path: `test-results/capturas/${info.project.name}-1-panel.png`, fullPage: true })

  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Usuarios' }).click()
  await page.getByRole('button', { name: 'Nuevo usuario' }).click()
  const form = page.getByRole('form', { name: 'Nuevo usuario' })
  await form.getByLabel('Nombre completo').fill('Prueba E2E Trabajador')
  await form.getByLabel('Correo electrónico').fill(workerEmail)
  await form.getByLabel('Rol').selectOption('TRABAJADOR')
  await form.getByLabel('Contraseña inicial').fill(WORKER_PASSWORD)
  await form.getByRole('button', { name: 'Crear usuario' }).click()
  await expect(page.getByText(`Usuario ${workerEmail} creado.`)).toBeVisible()
  await expect(page.getByRole('list', { name: 'Lista de usuarios' })).toContainText(workerEmail)
  await page.screenshot({ path: `test-results/capturas/${info.project.name}-2-usuarios.png`, fullPage: true })

  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await expect(page.getByRole('button', { name: 'Entrar' })).toBeVisible()

  // --- Trabajador
  await login(page, workerEmail, WORKER_PASSWORD)
  // Usuario TRABAJADOR sin ficha de trabajador: entra en su zona y se le indica que avise a la oficina
  await expect(page.getByRole('heading', { name: 'Hola, Prueba E2E Trabajador' })).toBeVisible()
  await expect(page.getByRole('alert')).toContainText('no está vinculado a una ficha de trabajador')
  await expect(page).toHaveURL(/\/trabajador$/)
  await page.screenshot({ path: `test-results/capturas/${info.project.name}-3-trabajador.png`, fullPage: true })

  // Intentar entrar al panel por URL lo devuelve a su agenda
  await page.goto('/panel/usuarios')
  await expect(page).toHaveURL(/\/trabajador$/)

  // Recargar la página mantiene la sesión (renovación con la cookie HttpOnly)
  await page.reload()
  await expect(page.getByRole('heading', { name: 'Hola, Prueba E2E Trabajador' })).toBeVisible()
  const cookies = await page.context().cookies()
  const refresh = cookies.find((c) => c.name === 'pv_refresh')
  expect(refresh?.httpOnly).toBe(true)
  expect(refresh?.sameSite).toBe('Strict')
  expect(await page.evaluate(() => document.cookie)).not.toContain('pv_refresh')
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toContain('eyJ') // ningún JWT guardado

  // Cerrar sesión: la ruta protegida vuelve a pedir login
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
  await page.goto('/trabajador')
  await expect(page.getByRole('button', { name: 'Entrar' })).toBeVisible()
})
