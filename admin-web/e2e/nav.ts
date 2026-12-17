import type { Page } from '@playwright/test'

/** Espera a que haya cabecera y dice si el menú está recogido en el botón de hamburguesa (móvil y tableta). */
async function usesMenuButton(page: Page): Promise<boolean> {
  const toggle = page.getByRole('button', { name: 'Menú', exact: true })
  const logout = page.getByRole('button', { name: 'Cerrar sesión' })
  await toggle.or(logout).first().waitFor()
  return toggle.isVisible()
}

/** Abre una sección del menú principal: pestañas en escritorio, menú de hamburguesa en móvil. */
export async function goToSection(page: Page, name: string) {
  if (await usesMenuButton(page)) {
    await page.getByRole('button', { name: 'Menú', exact: true }).click()
    await page.getByRole('navigation', { name: 'Menú principal', exact: true }).getByRole('link', { name, exact: true }).click()
  } else {
    await page.getByRole('navigation', { name: 'Principal', exact: true }).getByRole('link', { name, exact: true }).click()
  }
}

/** Cierra la sesión: en móvil, la oficina lo tiene dentro del menú de hamburguesa. */
export async function signOut(page: Page) {
  if (await usesMenuButton(page)) await page.getByRole('button', { name: 'Menú', exact: true }).click()
  await page.getByRole('button', { name: 'Cerrar sesión' }).click()
}

/** Contraseña vigente de cada persona creada en las pruebas (tras el cambio obligatorio de la provisional). */
const currentPassword = new Map<string, string>()

/**
 * Si tras entrar la app pide cambiar la contraseña provisional (personas dadas de alta por la oficina), la cambia
 * como haría la persona, vuelve a entrar con la nueva y la recuerda para los siguientes inicios de sesión.
 */
export async function completeProvisionalIfAsked(page: Page, email: string, password: string) {
  const change = page.getByRole('button', { name: 'Cambiar contraseña' })
  const inside = page.getByRole('button', { name: 'Cerrar sesión' }).or(page.getByRole('button', { name: 'Menú', exact: true }))
  const error = page.getByRole('alert')
  await change.or(inside).or(error).first().waitFor()
  if (!(await change.isVisible())) return
  const next = `${password} elegida`
  await page.getByLabel('Contraseña provisional (la del correo)', { exact: true }).fill(password)
  await page.getByLabel('Nueva contraseña', { exact: true }).fill(next)
  await page.getByLabel('Repite la nueva contraseña', { exact: true }).fill(next)
  await change.click()
  // Se cierra la sesión y vuelve a la entrada: se entra con la contraseña elegida
  await page.getByRole('button', { name: 'Entrar' }).waitFor()
  currentPassword.set(email, next)
  await page.getByLabel('Correo electrónico').fill(email)
  await page.getByLabel('Contraseña', { exact: true }).fill(next)
  await page.getByRole('button', { name: 'Entrar' }).click()
}

/** Inicia sesión (con la contraseña vigente si ya se cambió la provisional) y completa el cambio si se pide. */
export async function signIn(page: Page, email: string, password: string) {
  const pwd = currentPassword.get(email) ?? password
  await page.goto('/login')
  await page.getByLabel('Correo electrónico').fill(email)
  await page.getByLabel('Contraseña', { exact: true }).fill(pwd)
  await page.getByRole('button', { name: 'Entrar' }).click()
  await completeProvisionalIfAsked(page, email, pwd)
}

/** Contraseña con la que entra ahora esa persona (la elegida si ya cambió la provisional). */
export function passwordOf(email: string, initial: string): string {
  return currentPassword.get(email) ?? initial
}
