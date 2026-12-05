/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  // En desarrollo, /api se reenvía al backend: sin CORS y sin URLs fijas en el código.
  const proxyTarget = env.VITE_DEV_PROXY_TARGET || 'http://localhost:8080'
  const proxy = { '/api': { target: proxyTarget, changeOrigin: true } }
  // Para probar la app instalable en un móvil hace falta HTTPS: un túnel (p. ej. *.trycloudflare.com) apunta aquí.
  // VITE_ALLOWED_HOSTS=.trycloudflare.com (separados por comas)
  const allowedHosts = env.VITE_ALLOWED_HOSTS ? env.VITE_ALLOWED_HOSTS.split(',').map((h) => h.trim()) : undefined

  return {
    plugins: [react(), tailwindcss()],
    server: {
      port: 5173,
      proxy,
      allowedHosts,
      // En Docker sobre Windows los cambios de los ficheros montados no generan eventos: se sondea
      watch: env.VITE_USE_POLLING === 'true' ? { usePolling: true, interval: 500 } : undefined,
    },
    // Vista previa de la versión de producción (service worker con caché real): npm run build && npx vite preview
    preview: { port: 4173, proxy, allowedHosts },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      css: false,
      include: ['src/**/*.test.{ts,tsx}'], // e2e/ lo ejecuta Playwright
      testTimeout: 20000,
    },
  }
})
