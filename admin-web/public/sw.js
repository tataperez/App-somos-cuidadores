/*
 * Service worker de Somos Cuidadores PV (Fases 9 y 11).
 *  - Avisos push: los muestra aunque la app esté cerrada y, al tocarlos, abre la pantalla del aviso.
 *  - App instalable: guarda solo los archivos de la app (JS/CSS con huella, iconos) para que arranque rápido.
 *  - Nunca guarda respuestas de la API: los datos (agenda, personas atendidas, notas de cuidado) no se quedan en
 *    el teléfono. Sin conexión se muestra una página que lo explica.
 */
const VERSION = 'pv-v1'
const STATIC_CACHE = `${VERSION}-static`
const PRECACHE = [
  '/offline.html',
  '/manifest.webmanifest',
  '/icons/icon-192.png',
  '/icons/badge-96.png',
]
const MAX_STATIC_ENTRIES = 80

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(STATIC_CACHE)
      .then((cache) => cache.addAll(PRECACHE))
      .then(() => self.skipWaiting()),
  )
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      for (const key of await caches.keys()) {
        if (!key.startsWith(VERSION)) await caches.delete(key) // versiones anteriores
      }
      await self.clients.claim()
    })(),
  )
})

self.addEventListener('fetch', (event) => {
  const request = event.request
  if (request.method !== 'GET') return
  const url = new URL(request.url)
  if (url.origin !== self.location.origin) return
  if (url.pathname.startsWith('/api/')) return // la API siempre va a la red y no se guarda

  if (request.mode === 'navigate') {
    event.respondWith(fetch(request).catch(() => caches.match('/offline.html')))
    return
  }
  // Archivos de la versión publicada: llevan huella en el nombre, así que no cambian nunca
  if (url.pathname.startsWith('/assets/') || url.pathname.startsWith('/icons/')) {
    event.respondWith(cacheFirst(request))
  }
})

async function cacheFirst(request) {
  const cache = await caches.open(STATIC_CACHE)
  const cached = await cache.match(request)
  if (cached) return cached
  const response = await fetch(request)
  if (response.ok) {
    await cache.put(request, response.clone())
    trim(cache)
  }
  return response
}

/** Las versiones antiguas de los archivos se van quedando: se borran las más viejas. */
async function trim(cache) {
  const keys = await cache.keys()
  const extra = keys.filter((k) => new URL(k.url).pathname.startsWith('/assets/')).length - MAX_STATIC_ENTRIES
  for (let i = 0; i < extra; i++) await cache.delete(keys[i])
}

// ------------------------------------------------------------------ avisos push

self.addEventListener('push', (event) => {
  let data = {}
  try {
    data = event.data ? event.data.json() : {}
  } catch {
    data = { body: event.data ? event.data.text() : '' }
  }
  event.waitUntil(
    (async () => {
      // Si la app está abierta, se le avisa para que actualice la campana y toque su sonido
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true })
      for (const w of windows) w.postMessage({ type: 'pv-aviso' })
      await self.registration.showNotification(data.title || 'Somos Cuidadores PV', {
        body: data.body || '',
        tag: data.tag,
        lang: 'es',
        icon: '/icons/icon-192.png',
        badge: '/icons/badge-96.png',
        vibrate: [120, 60, 120],
        renotify: !!data.tag,
        data: { link: data.link || '/' },
      })
    })(),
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
