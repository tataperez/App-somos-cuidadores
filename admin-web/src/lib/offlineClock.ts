import { ApiError } from '../api/client'

/**
 * Fichajes guardados sin conexión. Si al fichar la entrada o finalizar un servicio no hay conexión, el móvil guarda
 * la hora en que se pulsó y lo envía en cuanto vuelve la conexión. El servidor la valida (no en el futuro, no más
 * de 48 h) y anota cuándo llegó. La cola es de cada persona: otra que entre en el mismo móvil no la envía.
 * Solo guarda identificadores, horas, km y la nota: ningún dato de la persona atendida.
 */

/** in = fichar entrada, out = finalizar, travel = iniciar desplazamiento, arrive = he llegado. */
export type ClockAction = 'in' | 'out' | 'travel' | 'arrive'

export interface PendingClock {
  id: string
  serviceId: string
  action: ClockAction
  /** Hora en que se pulsó (ISO, reloj del móvil). */
  occurredAt: string
  body?: { note?: string; serviceKm?: number; lat?: number; lng?: number; accuracy?: number }
}

const PREFIX = 'pv-fichajes-pendientes:'

const keyFor = (userId: string) => PREFIX + userId

export function pendingClocks(userId: string): PendingClock[] {
  try {
    const raw = window.localStorage.getItem(keyFor(userId))
    const list = raw ? (JSON.parse(raw) as PendingClock[]) : []
    return Array.isArray(list) ? list : []
  } catch {
    return []
  }
}

function save(userId: string, list: PendingClock[]): boolean {
  try {
    if (list.length === 0) window.localStorage.removeItem(keyFor(userId))
    else window.localStorage.setItem(keyFor(userId), JSON.stringify(list))
    return true
  } catch {
    return false
  }
}

/** @returns si se pudo guardar (el almacenamiento del navegador puede estar bloqueado) */
export function enqueueClock(userId: string, item: Omit<PendingClock, 'id'>): boolean {
  const list = pendingClocks(userId).filter((p) => !(p.serviceId === item.serviceId && p.action === item.action))
  const id = typeof crypto !== 'undefined' && 'randomUUID' in crypto ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`
  return save(userId, [...list, { ...item, id }])
}

/** Sin conexión con el servidor (no una respuesta de error del servidor). */
export function isOffline(e: unknown): boolean {
  return e instanceof ApiError && e.status === null
}

/** El servidor ya tenía ese fichaje (p. ej. se envió dos veces): se da por hecho. */
const ALREADY_DONE = new Set(['entrada-ya-fichada', 'salida-ya-fichada', 'desplazamiento-ya-iniciado',
  'llegada-ya-registrada'])

/** Orden natural de los pasos de un servicio, para enviarlos en orden aunque se pulsaran casi a la vez. */
const RANK: Record<ClockAction, number> = { travel: 0, arrive: 1, in: 2, out: 3 }

export interface FlushResult<T> {
  sent: T[]
  /** Rechazados por el servidor, con su motivo: no se reintentan (la oficina debe revisarlos). */
  rejected: { item: PendingClock; message: string }[]
  /** Siguen pendientes (sin conexión o servidor no disponible). */
  remaining: number
}

/**
 * Envía los pendientes en orden (la entrada antes que la salida). Se detiene si vuelve a faltar la conexión o el
 * servidor falla (5xx): se reintentará más tarde.
 */
export async function flushClocks<T>(userId: string, send: (p: PendingClock) => Promise<T>): Promise<FlushResult<T>> {
  const result: FlushResult<T> = { sent: [], rejected: [], remaining: 0 }
  const queue = pendingClocks(userId).sort((a, b) =>
    a.occurredAt === b.occurredAt ? RANK[a.action] - RANK[b.action] : a.occurredAt.localeCompare(b.occurredAt))
  let i = 0
  for (; i < queue.length; i++) {
    const item = queue[i]
    try {
      result.sent.push(await send(item))
    } catch (e) {
      if (isOffline(e) || (e instanceof ApiError && (e.status ?? 0) >= 500)) break
      if (!(e instanceof ApiError && e.code && ALREADY_DONE.has(e.code))) {
        result.rejected.push({ item, message: e instanceof ApiError ? e.message : 'No se pudo enviar el fichaje.' })
      }
    }
    save(userId, queue.slice(i + 1))
  }
  result.remaining = queue.length - i
  return result
}
