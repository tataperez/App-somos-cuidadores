import type { GpsPoint } from '../api/records'

/**
 * Ubicación del móvil para el desplazamiento al servicio. Solo se usa entre «Iniciar desplazamiento» y «He llegado».
 * Límite de las apps web: con la pantalla bloqueada o en otra app el navegador deja de dar posiciones; por eso se
 * pide mantener la pantalla encendida (Wake Lock) y el servidor marca los tramos sin señal.
 */

export interface Position {
  lat: number
  lng: number
  accuracy: number
}

export type Permission = 'granted' | 'prompt' | 'denied' | 'unavailable'

export function geolocationAvailable(): boolean {
  return typeof navigator !== 'undefined' && 'geolocation' in navigator
}

/** Una posición, o null si no hay permiso, no hay señal o tarda demasiado (no bloquea el paso). */
export function currentPosition(timeoutMs = 15_000): Promise<Position | null> {
  if (!geolocationAvailable()) return Promise.resolve(null)
  return new Promise((resolve) => {
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ lat: p.coords.latitude, lng: p.coords.longitude, accuracy: p.coords.accuracy }),
      () => resolve(null),
      { enableHighAccuracy: true, timeout: timeoutMs, maximumAge: 10_000 },
    )
  })
}

/** Distancia en metros (haversine), igual que el servidor. */
export function distanceMeters(a: Position, b: Position): number {
  const r = 6_371_008.8
  const p1 = (a.lat * Math.PI) / 180
  const p2 = (b.lat * Math.PI) / 180
  const dp = p2 - p1
  const dl = ((b.lng - a.lng) * Math.PI) / 180
  const h = Math.sin(dp / 2) ** 2 + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) ** 2
  return 2 * r * Math.asin(Math.min(1, Math.sqrt(h)))
}

/** Mismos filtros que el servidor (para mostrar los km en directo; el servidor es quien los cuenta). */
export const MAX_ACCURACY_M = 50
const MIN_STEP_M = 10
const MAX_SPEED_KMH = 150

export interface Tracker {
  stop: () => void
}

/**
 * Sigue la posición: guarda solo los puntos útiles (precisión ≤ 50 m, ≥ 10 m o ≥ 30 s desde el anterior, sin saltos
 * imposibles) y los entrega en lotes. Ahorra batería y datos: el navegador avisa solo cuando hay cambios.
 */
export function trackPosition(onPoint: (p: GpsPoint, addedMeters: number) => void,
                              onError: (message: string) => void): Tracker {
  if (!geolocationAvailable()) {
    onError('Este dispositivo no permite usar la ubicación.')
    return { stop: () => undefined }
  }
  let last: (Position & { t: number }) | null = null
  const id = navigator.geolocation.watchPosition(
    (pos) => {
      const p = { lat: pos.coords.latitude, lng: pos.coords.longitude, accuracy: pos.coords.accuracy, t: pos.timestamp }
      if (p.accuracy > MAX_ACCURACY_M) return
      let added = 0
      if (last) {
        const d = distanceMeters(last, p)
        const seconds = (p.t - last.t) / 1000
        if (seconds <= 0) return
        if (d < MIN_STEP_M && seconds < 30) return
        if ((d / seconds) * 3.6 > MAX_SPEED_KMH) return
        added = d >= MIN_STEP_M ? d : 0
      }
      last = p
      onPoint({ at: new Date(p.t).toISOString(), lat: p.lat, lng: p.lng, accuracy: Math.round(p.accuracy * 10) / 10 }, added)
    },
    (err) => onError(err.code === err.PERMISSION_DENIED
      ? 'Sin permiso de ubicación: se registran las horas, pero no los km por GPS.'
      : 'No llega la señal GPS. Se seguirá intentando.'),
    { enableHighAccuracy: true, maximumAge: 5_000, timeout: 30_000 },
  )
  return { stop: () => navigator.geolocation.clearWatch(id) }
}

/** Mantiene la pantalla encendida mientras se registra (si el navegador lo permite). */
export async function keepScreenOn(): Promise<() => void> {
  try {
    const nav = navigator as Navigator & { wakeLock?: { request: (t: 'screen') => Promise<{ release: () => Promise<void> }> } }
    const lock = await nav.wakeLock?.request('screen')
    return () => { void lock?.release().catch(() => undefined) }
  } catch {
    return () => undefined
  }
}

/** Puntos pendientes de enviar de un desplazamiento (sobreviven a una recarga o a la falta de conexión). */
const KEY = (serviceId: string) => `pv-gps-pendiente:${serviceId}`

export function pendingPoints(serviceId: string): GpsPoint[] {
  try {
    const raw = window.localStorage.getItem(KEY(serviceId))
    return raw ? (JSON.parse(raw) as GpsPoint[]) : []
  } catch {
    return []
  }
}

export function savePendingPoints(serviceId: string, points: GpsPoint[]) {
  try {
    if (points.length === 0) window.localStorage.removeItem(KEY(serviceId))
    else window.localStorage.setItem(KEY(serviceId), JSON.stringify(points.slice(-2000)))
  } catch {
    // almacenamiento lleno o bloqueado: los puntos se pierden, el servidor marcará el hueco
  }
}

/** Enlace para abrir la ruta en la app de Google Maps del móvil (sin clave, gratis). */
export function directionsLink(destination: string, origin?: Position | null): string {
  const params = new URLSearchParams({ api: '1', destination: `${destination}, España`, travelmode: 'driving' })
  if (origin) params.set('origin', `${origin.lat},${origin.lng}`)
  return `https://www.google.com/maps/dir/?${params.toString()}`
}

/** Enlace a un punto en Google Maps (para la oficina). */
export function pointLink(lat: number, lng: number): string {
  return `https://www.google.com/maps/search/?api=1&query=${lat},${lng}`
}
