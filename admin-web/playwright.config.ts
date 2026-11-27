import { defineConfig, devices } from '@playwright/test'

/**
 * Pruebas de extremo a extremo contra la aplicación REAL (panel + backend + PostgreSQL), normalmente el
 * entorno de Docker Compose. Requieren las credenciales de un administrador en el entorno:
 *   E2E_ADMIN_EMAIL, E2E_ADMIN_PASSWORD   (p. ej. las BOOTSTRAP_ADMIN_* de infrastructure/.env)
 * Opcional: E2E_BASE_URL (por defecto http://localhost:5173) y PW_CHANNEL=msedge|chrome para usar el
 * navegador instalado en vez de descargar Chromium.
 */
const channel = process.env.PW_CHANNEL || undefined

export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: process.env.E2E_BASE_URL || 'http://localhost:5173',
    locale: 'es-ES',
    timezoneId: 'Europe/Madrid',
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
  projects: [
    { name: 'escritorio', use: { ...devices['Desktop Chrome'], channel } },
    { name: 'movil', use: { ...devices['Pixel 7'], channel } },
  ],
})
