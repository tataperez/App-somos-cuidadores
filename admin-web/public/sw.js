/*
 * Service worker de Somos Cuidadores PV (Fase 9): muestra los avisos push y, al tocarlos, abre la app en la
 * pantalla del aviso. El modo sin conexión y la instalación como app llegan en la Fase 11.
 */
self.addEventListener('install', () => self.skipWaiting())
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()))

self.addEventListener('push', (event) => {
  let data = {}
  try {
    data = event.data ? event.data.json() : {}
  } catch {
    data = { body: event.data ? event.data.text() : '' }
  }
  event.waitUntil(
    self.registration.showNotification(data.title || 'Somos Cuidadores PV', {
      body: data.body || '',
      tag: data.tag,
      lang: 'es',
      data: { link: data.link || '/' },
    }),
  )
})

self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  // Solo rutas de la propia app
  let url = new URL(event.notification.data?.link || '/', self.location.origin)
  if (url.origin !== self.location.origin) url = new URL('/', self.location.origin)
  event.waitUntil(
    (async () => {
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
      for (const w of windows) {
        if (new URL(w.url).origin === self.location.origin && 'focus' in w) {
          await w.focus()
          if ('navigate' in w) await w.navigate(url.href).catch(() => undefined)
          return
        }
      }
      await self.clients.openWindow(url.href)
    })(),
  )
})
