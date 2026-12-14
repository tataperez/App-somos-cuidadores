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
