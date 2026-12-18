import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import { agendaApi, type MyRate } from '../api/records'
import type { AgendaItem } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { dayLabelMadrid, groupByDay, Section, timeMadrid } from '../components/common'
import { Alert, Button, TextField } from '../components/ui'
import { enqueueClock, flushClocks, isOffline, pendingClocks, type ClockAction, type PendingClock } from '../lib/offlineClock'
import {
  currentPosition, directionsLink, keepScreenOn, pendingPoints, savePendingPoints, trackPosition, type Tracker,
} from '../lib/geo'

const HOUR = 60 * 60 * 1000

/**
 * Qué puede hacer el trabajador con el servicio ahora mismo: el desplazamiento se puede iniciar desde 3 h antes de
 * la recogida («previo») y la entrada desde 1 h antes («entrada»).
 */
type Stage = 'pronto' | 'previo' | 'entrada' | 'en-curso' | 'realizado' | 'avisar'

/** Servicio de la agenda con lo fichado sin conexión que aún no ha llegado al servidor. */
type Item = AgendaItem & { pendingSync?: ClockAction[] }

/** Aplica a la agenda los fichajes guardados sin conexión, para que se vean mientras se envían. */
function withPending(list: AgendaItem[], pending: PendingClock[]): Item[] {
  return list.map((s) => {
    const mine = pending.filter((p) => p.serviceId === s.serviceId)
    if (mine.length === 0) return s
    const item: Item = { ...s, pendingSync: mine.map((p) => p.action) }
    for (const p of mine) {
      if (p.action === 'in' && !item.actualStart) item.actualStart = p.occurredAt
      if (p.action === 'out' && !item.actualEnd) item.actualEnd = p.occurredAt
      if (p.action === 'travel' && !item.travelStartedAt) item.travelStartedAt = p.occurredAt
      if (p.action === 'arrive' && !item.arrivedAt) item.arrivedAt = p.occurredAt
    }
    return item
  })
}

/** "1 h 52 min" */
function duration(start?: string, end?: string): string | null {
  if (!start || !end) return null
  const minutes = Math.round((new Date(end).getTime() - new Date(start).getTime()) / 60_000)
  if (minutes <= 0) return null
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return h === 0 ? `${m} min` : m === 0 ? `${h} h` : `${h} h ${m} min`
}

function stage(s: AgendaItem, now: number): Stage {
  if (s.actualEnd || s.status === 'REALIZADO') return 'realizado'
  if (s.actualStart) return 'en-curso'
  const start = new Date(s.start).getTime()
  // Con fin abierto la entrada se puede fichar hasta 12 h después de la recogida (como en el servidor)
  const end = s.endOpen ? start + 12 * HOUR : new Date(s.end).getTime()
  if (now >= end) return 'avisar'
  if (now < start - 3 * HOUR) return 'pronto'
  return now < start - HOUR ? 'previo' : 'entrada'
}

const eurNumber = (n: number) => n.toLocaleString('es-ES', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

function mapsLink(address: string) {
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(address)}`
}

/** Agenda del trabajador: propuestas pendientes de respuesta y servicios asignados de los próximos 30 días. */
export default function WorkerAgenda() {
  const { user } = useAuth()
  const userId = user?.id ?? ''
  const [services, setServices] = useState<Item[] | null>(null)
  const [offers, setOffers] = useState<AgendaItem[]>([])
  const [rate, setRate] = useState<MyRate | undefined>()
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const [closing, setClosing] = useState<string | null>(null)
  // Reloj de la pantalla: el botón de fichar aparece solo cuando llega la hora, sin recargar
  const [now, setNow] = useState(() => Date.now())

  const flushing = useRef(false)

  const load = useCallback(async () => {
    try {
      const [s, o] = await Promise.all([agendaApi.services(), agendaApi.offers()])
      setServices(withPending(s, userId ? pendingClocks(userId) : []))
      setOffers(o)
    } catch (e) {
      // Sin conexión se mantiene la agenda que ya se ve: los fichajes se guardan en el móvil
      if (!isOffline(e)) setError(e instanceof ApiError ? e.message : 'No se pudo cargar tu agenda.')
    }
  }, [userId])

  // ------------------------------------------------------------------ desplazamiento con GPS
  const [noticeAccepted, setNoticeAccepted] = useState<boolean | null>(null)
  const [noticeFor, setNoticeFor] = useState<AgendaItem | null>(null)
  const [tracking, setTracking] = useState<{ serviceId: string; meters: number; gpsError?: string } | null>(null)
  const tracker = useRef<Tracker | null>(null)
  const releaseScreen = useRef<(() => void) | null>(null)
  const meters = useRef(0)

  /** Envía los puntos GPS guardados de un desplazamiento; sin conexión se quedan para el siguiente intento. */
  const sendPoints = useCallback(async (serviceId: string) => {
    const pts = pendingPoints(serviceId)
    if (pts.length === 0) return
    try {
      await agendaApi.travelPoints(serviceId, pts)
      savePendingPoints(serviceId, pendingPoints(serviceId).slice(pts.length))
    } catch {
      // sin conexión o aún sin el inicio en el servidor: se reintenta
    }
  }, [])

  const stopTracking = useCallback(() => {
    tracker.current?.stop()
    tracker.current = null
    releaseScreen.current?.()
    releaseScreen.current = null
    setTracking(null)
  }, [])

  const beginTracking = useCallback(async (serviceId: string, startKm = 0) => {
    if (tracker.current) return
    meters.current = startKm * 1000
    setTracking({ serviceId, meters: meters.current })
    tracker.current = trackPosition((pt, added) => {
      savePendingPoints(serviceId, [...pendingPoints(serviceId), pt])
      meters.current += added
      setTracking((t) => ({ serviceId, meters: meters.current, gpsError: t?.gpsError }))
    }, (msg) => setTracking((t) => (t ? { ...t, gpsError: msg } : t)))
    releaseScreen.current = await keepScreenOn()
  }, [])

  useEffect(() => {
    agendaApi.myRate().then(setRate).catch(() => setRate(undefined))
  }, [])

  useEffect(() => {
    agendaApi.locationNotice().then((n) => setNoticeAccepted(!!n.acceptedAt)).catch(() => setNoticeAccepted(null))
  }, [])

  // Mientras se registra, los puntos se envían cada 30 s (pocos datos y poca batería)
  const trackingId = tracking?.serviceId
  useEffect(() => {
    if (!trackingId) return
    const id = window.setInterval(() => void sendPoints(trackingId), 30_000)
    return () => window.clearInterval(id)
  }, [trackingId, sendPoints])

  useEffect(() => () => stopTracking(), [stopTracking])

  // Si se recarga la app a mitad de un desplazamiento, se retoma el registro
  useEffect(() => {
    const open = services?.find((s) => s.travelStartedAt && !s.arrivedAt && !s.actualStart)
    if (open && !tracker.current) void beginTracking(open.serviceId, open.gpsKm ?? 0)
  }, [services, beginTracking])

  /** Envía los fichajes guardados sin conexión (al abrir, al volver la conexión y cada minuto). */
  const sync = useCallback(async () => {
    if (!userId || flushing.current || pendingClocks(userId).length === 0) return
    flushing.current = true
    try {
      const r = await flushClocks(userId, async (p) => {
        switch (p.action) {
          case 'travel': return agendaApi.travelStart(p.serviceId, { ...p.body, occurredAt: p.occurredAt })
          case 'arrive':
            await sendPoints(p.serviceId) // los puntos del trayecto, antes de cerrar la llegada
            return agendaApi.travelArrive(p.serviceId, { ...p.body, occurredAt: p.occurredAt })
          case 'in': return agendaApi.checkIn(p.serviceId, p.occurredAt)
          default: return agendaApi.checkOut(p.serviceId, { ...p.body, occurredAt: p.occurredAt })
        }
      })
      if (r.sent.length > 0) {
        setMessage(r.sent.length === 1 ? 'Se ha enviado el fichaje que guardaste sin conexión.'
          : `Se han enviado ${r.sent.length} fichajes que guardaste sin conexión.`)
      }
      if (r.rejected.length > 0) {
        setError(`No se pudo registrar un fichaje guardado sin conexión: ${r.rejected[0].message} Avisa a la oficina.`)
      }
      if (r.sent.length > 0 || r.rejected.length > 0) await load()
    } finally {
      flushing.current = false
    }
  }, [userId, load])

  useEffect(() => {
    void load().then(() => sync())
    const online = () => void sync()
    window.addEventListener('online', online)
    return () => window.removeEventListener('online', online)
  }, [load, sync])

  // Con ofertas abiertas se refresca cada 20 s (otra persona puede aceptarlas); si no, cada minuto.
  // Al volver a la app también, para no ver una oferta que ya tiene otra trabajadora.
  const hasOffers = offers.length > 0
  useEffect(() => {
    const t = window.setInterval(() => {
      setNow(Date.now())
      void load().then(() => sync())
    }, hasOffers ? 20_000 : 60_000)
    const visible = () => {
      if (document.visibilityState === 'visible') {
        setNow(Date.now())
        void load().then(() => sync())
      }
    }
    document.addEventListener('visibilitychange', visible)
    return () => {
      window.clearInterval(t)
      document.removeEventListener('visibilitychange', visible)
    }
  }, [load, sync, hasOffers])

  const respond = async (item: AgendaItem, accept: boolean) => {
    setBusy(item.assignmentId)
    setError(null)
    try {
      if (accept) await agendaApi.accept(item.assignmentId)
      else await agendaApi.reject(item.assignmentId)
      setMessage(accept ? 'Servicio aceptado: es tuyo y ya está en tu agenda.' : 'Has rechazado el servicio.')
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo enviar tu respuesta.')
    } finally {
      setBusy(null)
      await load()
    }
  }

  const travelError = async (e: unknown, s: AgendaItem) => {
    if (e instanceof ApiError && e.code === 'aviso-ubicacion-pendiente') {
      setNoticeAccepted(false)
      setNoticeFor(s)
    } else if (e instanceof ApiError && (e.code === 'desplazamiento-ya-iniciado' || e.code === 'llegada-ya-registrada')) {
      await load()
    } else {
      setError(e instanceof ApiError ? e.message : 'No se pudo registrar. Inténtalo de nuevo.')
    }
  }

  /** «Iniciar desplazamiento»: hora del servidor, posición inicial si hay permiso y registro GPS hasta la llegada. */
  const startTravel = async (s: AgendaItem, accepted: boolean | null = noticeAccepted) => {
    if (busy !== null) return
    if (accepted === false) {
      setNoticeFor(s)
      return
    }
    setBusy(s.serviceId)
    setError(null)
    setMessage(null)
    const pressedAt = new Date().toISOString()
    const pos = await currentPosition()
    const body = pos ? { lat: pos.lat, lng: pos.lng, accuracy: Math.round(pos.accuracy * 10) / 10 } : {}
    const noGps = pos ? '' : ' Sin ubicación (permiso o señal): se registran las horas, pero no los km por GPS.'
    try {
      const t = await agendaApi.travelStart(s.serviceId, body)
      setServices((list) => (list ?? []).map((x) => (x.serviceId === s.serviceId
        ? { ...x, travelStartedAt: t.startedAt, gpsKm: t.gpsKm } : x)))
      setMessage(`Desplazamiento iniciado a las ${timeMadrid(t.startedAt)}.${noGps}`)
      void beginTracking(s.serviceId)
    } catch (e) {
      if (isOffline(e) && userId && enqueueClock(userId, { serviceId: s.serviceId, action: 'travel', occurredAt: pressedAt, body })) {
        setServices((list) => withPending((list ?? []).map((x) => ({ ...x, pendingSync: undefined })), pendingClocks(userId)))
        setMessage(`Sin conexión: hemos guardado el inicio del desplazamiento de las ${timeMadrid(pressedAt)}. Se enviará solo.`)
        void beginTracking(s.serviceId)
      } else {
        await travelError(e, s)
      }
    } finally {
      setBusy(null)
    }
  }

  const acceptNotice = async () => {
    const s = noticeFor
    try {
      await agendaApi.acceptLocationNotice()
      setNoticeAccepted(true)
      setNoticeFor(null)
      if (s) await startTravel(s, true)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar. Inténtalo de nuevo.')
    }
  }

  /**
   * «He llegado»: hora del servidor, posición de llegada y fin del registro GPS. Si ya se puede empezar (desde 1 h
   * antes de la recogida), en el mismo toque se inicia el servicio: así nunca queda sin iniciar y se puede finalizar.
   */
  const arrive = async (s: AgendaItem) => {
    if (busy !== null) return
    setBusy(s.serviceId)
    setError(null)
    setMessage(null)
    let arrived = false
    const pressedAt = new Date().toISOString()
    const pos = await currentPosition(8_000)
    const body = pos ? { lat: pos.lat, lng: pos.lng, accuracy: Math.round(pos.accuracy * 10) / 10 } : {}
    await sendPoints(s.serviceId)
    try {
      const t = await agendaApi.travelArrive(s.serviceId, body)
      stopTracking()
      savePendingPoints(s.serviceId, [])
      setServices((list) => (list ?? []).map((x) => (x.serviceId === s.serviceId
        ? { ...x, arrivedAt: t.arrivedAt, gpsKm: t.gpsKm } : x)))
      setMessage(`Llegada registrada a las ${timeMadrid(t.arrivedAt ?? pressedAt)}. Hemos avisado a la oficina.`)
      arrived = true
    } catch (e) {
      if (isOffline(e) && userId && enqueueClock(userId, { serviceId: s.serviceId, action: 'arrive', occurredAt: pressedAt, body })) {
        stopTracking()
        setServices((list) => withPending((list ?? []).map((x) => ({ ...x, pendingSync: undefined })), pendingClocks(userId)))
        setMessage(`Sin conexión: hemos guardado tu llegada de las ${timeMadrid(pressedAt)}. Se enviará sola.`)
        arrived = true
      } else {
        await travelError(e, s)
      }
    } finally {
      setBusy(null)
    }
    if (arrived && stage(s, Date.now()) === 'entrada') {
      await clock(s, 'in', {}, 'Llegada registrada. ')
    }
  }

  const clock = async (s: AgendaItem, action: ClockAction, body: { note?: string; serviceKm?: number } = {}, intro = '') => {
    // Al empezar o terminar el servicio ya no hay desplazamiento que registrar
    if (tracking?.serviceId === s.serviceId) stopTracking()
    // Se pulsa una sola vez: mientras se envía, los botones quedan desactivados
    if (busy !== null) return
    setBusy(s.serviceId)
    setError(null)
    setMessage(null)
    const pressedAt = new Date().toISOString()
    // Si este servicio tiene algo guardado sin conexión, va detrás en la misma cola (la entrada antes que la salida)
    if (userId && pendingClocks(userId).some((p) => p.serviceId === s.serviceId)
        && enqueueClock(userId, { serviceId: s.serviceId, action, occurredAt: pressedAt, body })) {
      setServices((list) => withPending((list ?? []).map((x) => ({ ...x, pendingSync: undefined })), pendingClocks(userId)))
      setClosing(null)
      setBusy(null)
      await sync()
      return
    }
    try {
      // En línea la hora la pone el servidor, no el móvil
      const updated = action === 'in' ? await agendaApi.checkIn(s.serviceId) : await agendaApi.checkOut(s.serviceId, body)
      setServices((list) => (list ?? []).map((x) => (x.serviceId === updated.serviceId ? updated : x)))
      setMessage(action === 'in' ? `${intro}Servicio iniciado a las ${timeMadrid(updated.actualStart ?? '')}. Al terminar, pulsa «Finalizar servicio».`
        : `Servicio finalizado a las ${timeMadrid(updated.actualEnd ?? '')}. Hemos avisado a la oficina. ¡Gracias!`)
      setClosing(null)
    } catch (e) {
      if (isOffline(e) && userId && enqueueClock(userId, { serviceId: s.serviceId, action, occurredAt: pressedAt, body })) {
        setServices((list) => withPending((list ?? []).map((x) => ({ ...x, pendingSync: undefined })), pendingClocks(userId)))
        setMessage(`${intro}Sin conexión: hemos guardado ${action === 'in' ? 'el inicio del servicio' : 'la finalización'} de las ${timeMadrid(pressedAt)} `
          + 'en este móvil. Se enviará sola en cuanto vuelva la conexión.')
        setClosing(null)
      } else if (e instanceof ApiError && (e.code === 'salida-ya-fichada' || e.code === 'entrada-ya-fichada')) {
        setMessage(action === 'out' ? 'Este servicio ya estaba finalizado.' : 'Este servicio ya estaba iniciado.')
        setClosing(null)
        await load()
      } else {
        setError(e instanceof ApiError ? e.message : 'No se pudo fichar. Inténtalo de nuevo.')
      }
    } finally {
      setBusy(null)
    }
  }

  return (
    <>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {noticeFor && <LocationNotice onAccept={() => void acceptNotice()} onCancel={() => setNoticeFor(null)} />}
      {offers.length > 0 && (
        <Section title={`Servicios disponibles (${offers.length})`}>
          <p className="mb-2 text-sm text-ink/70">Se asigna a la primera persona que acepta.</p>
          {rate && (
            <p className="mb-2 rounded-lg bg-paper p-2 text-sm">
              <span className="font-medium">Tu tarifa:</span> {eurNumber(rate.hourlyAmount)} €/h de lunes a viernes
              {rate.weekendHourlyAmount !== undefined && ` · ${eurNumber(rate.weekendHourlyAmount)} €/h fines de semana y festivos`}
              {` · ${eurNumber(rate.perKmAmount)} €/km`}
            </p>
          )}
          <ul className="divide-y divide-ink/10" aria-label="Servicios disponibles">
            {offers.map((o) => (
              <li key={o.assignmentId} className="flex flex-wrap items-center justify-between gap-3 py-3">
                <div className="min-w-0">
                  <p className="font-medium">{dayLabelMadrid(o.start)}, {o.endOpen ? `recogida a las ${timeMadrid(o.start)} · fin abierto` : `${timeMadrid(o.start)}–${timeMadrid(o.end)}`}</p>
                  <p className="text-sm text-ink/70">{o.typeName} · {o.recipientName}</p>
                  <p className="text-sm">
                    <span className="text-ink/70">Recogida en </span>
                    <a className="text-brand underline" href={directionsLink(o.address)} target="_blank" rel="noreferrer">{o.address}</a>
                  </p>
                </div>
                <div className="flex gap-2">
                  <Button disabled={busy !== null} onClick={() => void respond(o, true)}>Aceptar</Button>
                  <Button variant="secondary" disabled={busy !== null} onClick={() => void respond(o, false)}>Rechazar</Button>
                </div>
              </li>
            ))}
          </ul>
        </Section>
      )}
      <Section title="Mi agenda">
        {!services && !error && <p>Cargando…</p>}
        {services && services.length === 0 && <p className="text-ink/70">No tienes servicios asignados en los próximos 30 días.</p>}
        {services && groupByDay(services, (s) => s.start).map(([day, items]) => (
          <div key={day} className="mb-4">
            <h3 className="mb-1 font-medium text-ink/80">{dayLabelMadrid(items[0].start)}</h3>
            <ul className="divide-y divide-ink/10 rounded-md border border-ink/10" aria-label={`Servicios del ${day}`}>
              {items.map((s) => (
                <li key={s.assignmentId} className="space-y-1 p-3">
                  <p className="font-medium">
                    {s.endOpen ? `Recogida ${timeMadrid(s.start)} · fin abierto` : `${timeMadrid(s.start)}–${timeMadrid(s.end)}`} · {s.typeName}
                  </p>
                  <p>{s.recipientName}{s.phone && <> · <a className="text-brand underline" href={`tel:${s.phone}`}>{s.phone}</a></>}</p>
                  <p className="text-sm">
                    <a className="text-brand underline" href={mapsLink(s.address)} target="_blank" rel="noreferrer">{s.address}</a>
                  </p>
                  {s.instructions && <p className="text-sm"><span className="font-medium">Instrucciones:</span> {s.instructions}</p>}
                  {s.careNotes && <p className="rounded bg-paper p-2 text-sm"><span className="font-medium">Notas de cuidado:</span> {s.careNotes}</p>}
                  <ClockControls item={s} stage={stage(s, now)} busy={busy !== null} closing={closing === s.serviceId}
                    tracking={tracking?.serviceId === s.serviceId ? tracking : null}
                    onStartTravel={() => void startTravel(s)}
                    onArrive={() => void arrive(s)}
                    onCheckIn={() => void clock(s, 'in')}
                    onStartClosing={() => setClosing(s.serviceId)}
                    onCancelClosing={() => setClosing(null)}
                    onCheckOut={(body) => void clock(s, 'out', body)} />
                </li>
              ))}
            </ul>
          </div>
        ))}
      </Section>
    </>
  )
}

function ClockControls({ item, stage, busy, closing, tracking, onStartTravel, onArrive, onCheckIn, onStartClosing,
  onCancelClosing, onCheckOut }: {
  item: Item
  stage: Stage
  busy: boolean
  closing: boolean
  tracking: { meters: number; gpsError?: string } | null
  onStartTravel: () => void
  onArrive: () => void
  onCheckIn: () => void
  onStartClosing: () => void
  onCancelClosing: () => void
  onCheckOut: (body: { note?: string; serviceKm?: number }) => void
}) {
  const waiting = item.pendingSync && item.pendingSync.length > 0
  const pendingNote = waiting && (
    <p className="flex items-center gap-2 text-sm font-medium text-warn" role="status">
      <span aria-hidden="true" className="inline-block h-2 w-2 rounded-full bg-warn-line" />
      Guardado sin conexión: se enviará cuando vuelva la conexión.
    </p>
  )
  const travelLine = item.travelStartedAt && item.arrivedAt && (
    <p className="text-sm text-muted">
      Desplazamiento: {timeMadrid(item.travelStartedAt)}–{timeMadrid(item.arrivedAt)}
      {duration(item.travelStartedAt, item.arrivedAt) && ` · ${duration(item.travelStartedAt, item.arrivedAt)}`}
      {item.gpsKm !== undefined && item.gpsKm > 0 && ` · ${item.gpsKm.toLocaleString('es-ES', { maximumFractionDigits: 1 })} km por GPS`}
    </p>
  )
  if (stage === 'realizado') {
    const d = duration(item.actualStart, item.actualEnd)
    return (
      <div className="space-y-1 pt-1">
        <p className="text-sm font-semibold text-ok">
          Finalizado{item.actualStart && item.actualEnd && `: ${timeMadrid(item.actualStart)}–${timeMadrid(item.actualEnd)}`}
          {d && <span className="font-normal text-muted"> · {d}</span>}
        </p>
        {travelLine}
        {pendingNote}
      </div>
    )
  }
  if (stage === 'pronto') return null
  if (stage === 'avisar') {
    return <p className="text-sm text-amber-900">No iniciaste este servicio en la app. Avisa a la oficina para que registre las horas.</p>
  }
  if (stage === 'previo' || stage === 'entrada') {
    const route = (
      <a href={directionsLink(item.address)} target="_blank" rel="noreferrer"
        className="inline-flex min-h-11 items-center justify-center gap-2 rounded-lg border border-line-strong bg-white px-4 font-semibold hover:bg-paper focus-visible:outline-2 focus-visible:outline-brand">
        Cómo llegar (Google Maps)
      </a>
    )
    // Antes de salir: iniciar el desplazamiento, o iniciar el servicio directamente si ya está allí
    // (o si se desplaza con otra app)
    if (!item.travelStartedAt) {
      return (
        <div className="space-y-2 pt-2">
          <div className="grid gap-2 sm:grid-cols-2">
            <Button className="min-h-14 w-full rounded-xl! text-lg" disabled={busy} onClick={onStartTravel}>Iniciar desplazamiento</Button>
            {stage === 'entrada' && (
              <Button variant="secondary" className="min-h-14 w-full rounded-xl! text-lg" disabled={busy} onClick={onCheckIn}>Iniciar servicio</Button>
            )}
          </div>
          {stage === 'previo' && <p className="text-sm text-muted">Podrás iniciar el servicio desde una hora antes de la recogida.</p>}
          {route}
          {pendingNote}
        </div>
      )
    }
    // En camino: registro GPS en directo y «He llegado»
    if (!item.arrivedAt) {
      const km = (tracking?.meters ?? (item.gpsKm ?? 0) * 1000) / 1000
      return (
        <div className="space-y-3 pt-2">
          <div className="rounded-xl border-2 border-brand/30 bg-brand-soft/40 p-3" role="status">
            <p className="font-semibold text-brand">En camino desde las {timeMadrid(item.travelStartedAt)}</p>
            <p className="text-sm">
              {km.toLocaleString('es-ES', { maximumFractionDigits: 1, minimumFractionDigits: 1 })} km recorridos por GPS
              {tracking ? '' : ' (registro en pausa)'}
            </p>
            {tracking?.gpsError && <p className="mt-1 text-sm text-warn">{tracking.gpsError}</p>}
            <p className="mt-1 text-xs text-muted">
              Mantén esta pantalla abierta: si la bloqueas o cambias de app, el GPS se pausa y esos km pueden quedar cortos.
            </p>
          </div>
          <Button className="min-h-14 w-full rounded-xl! text-lg" disabled={busy} onClick={onArrive}>
            {stage === 'entrada' ? 'He llegado: iniciar servicio' : 'He llegado'}
          </Button>
          <div className="flex flex-wrap gap-2">
            {route}
            {stage === 'entrada' && (
              <Button variant="secondary" disabled={busy} onClick={onCheckIn}>Iniciar servicio sin registrar la llegada</Button>
            )}
          </div>
          {pendingNote}
        </div>
      )
    }
    // Ya ha llegado: empezar el servicio
    return (
      <div className="space-y-2 pt-2">
        <p className="text-sm font-semibold text-ok">
          Has llegado a las {timeMadrid(item.arrivedAt)}
          {duration(item.travelStartedAt, item.arrivedAt) && ` · desplazamiento de ${duration(item.travelStartedAt, item.arrivedAt)}`}
        </p>
        {stage === 'entrada'
          ? <Button className="min-h-14 w-full rounded-xl! text-lg" disabled={busy} onClick={onCheckIn}>Iniciar servicio</Button>
          : <p className="text-sm text-muted">Podrás iniciar el servicio desde una hora antes de la recogida.</p>}
        {pendingNote}
      </div>
    )
  }
  return (
    <div className="space-y-3 pt-2">
      <p className="flex items-center gap-2 text-sm font-semibold text-brand">
        <span aria-hidden="true" className="relative flex h-2.5 w-2.5">
          <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-brand/60" />
          <span className="relative inline-flex h-2.5 w-2.5 rounded-full bg-brand" />
        </span>
        En curso desde las {timeMadrid(item.actualStart ?? '')}
      </p>
      {pendingNote}
      {closing ? <FinishForm busy={busy} onCancel={onCancelClosing} onSubmit={onCheckOut} />
        : (
          <Button className="min-h-14 w-full gap-2 rounded-xl! text-lg" disabled={busy} onClick={onStartClosing}>
            <svg viewBox="0 0 24 24" aria-hidden="true" className="h-6 w-6" fill="none" stroke="currentColor" strokeWidth="2"
              strokeLinecap="round" strokeLinejoin="round"><circle cx="12" cy="12" r="9" /><path d="m8.5 12.5 2.5 2.5 4.5-5" /></svg>
            Finalizar servicio
          </Button>
        )}
    </div>
  )
}

/** Confirmación de la finalización: la hora la registra el servidor al confirmar; aquí solo km y nota opcionales. */
function FinishForm({ busy, onSubmit, onCancel }: {
  busy: boolean
  onSubmit: (body: { note?: string; serviceKm?: number }) => void
  onCancel: () => void
}) {
  const [serviceKm, setServiceKm] = useState('')
  const [note, setNote] = useState('')
  const [error, setError] = useState<string | undefined>()
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const km = serviceKm.trim() === '' ? undefined : Number(serviceKm.replace(',', '.'))
    if (km !== undefined && (Number.isNaN(km) || km < 0 || km > 2000)) {
      setError('Indica un número de km entre 0 y 2000')
      return
    }
    onSubmit({ serviceKm: km, note: note.trim() || undefined })
  }
  return (
    <form onSubmit={submit} aria-label="Finalizar servicio"
      className="grid animate-page-in gap-3 rounded-2xl border-2 border-brand/30 bg-brand-soft/40 p-4 sm:grid-cols-2">
      <div className="sm:col-span-2">
        <p className="text-lg font-bold tracking-tight">¿Estás seguro de que deseas finalizar este servicio?</p>
        <p className="mt-1 text-sm text-muted">Se registrará la hora actual como hora de finalización y avisaremos a la oficina.</p>
      </div>
      <TextField label="Km con la persona (opcional)" inputMode="decimal" value={serviceKm} error={error}
        hint="Solo si la acompañaste o hiciste recados en coche" onChange={(e) => setServiceKm(e.target.value)} />
      <TextField label="Nota (opcional)" value={note} onChange={(e) => setNote(e.target.value)} />
      <div className="flex flex-col gap-2 sm:col-span-2 sm:flex-row">
        <Button type="submit" className="min-h-12 flex-1 rounded-xl! text-base" disabled={busy}>Sí, finalizar</Button>
        <Button type="button" variant="secondary" className="min-h-12 rounded-xl!" onClick={onCancel}>Volver</Button>
      </div>
    </form>
  )
}

/**
 * Aviso de geolocalización (art. 90 LOPDGDD): se informa antes del primer uso y queda constancia de la aceptación.
 * Texto provisional: debe validarlo el asesor o delegado de protección de datos de la empresa.
 */
function LocationNotice({ onAccept, onCancel }: { onAccept: () => void; onCancel: () => void }) {
  return (
    <div role="dialog" aria-modal="true" aria-labelledby="aviso-ubicacion" className="fixed inset-0 z-50 flex items-end justify-center bg-ink/40 p-3 sm:items-center">
      <div className="max-h-[90dvh] w-full max-w-lg animate-page-in overflow-y-auto rounded-2xl bg-white p-5 shadow-xl">
        <h2 id="aviso-ubicacion" className="text-xl font-bold tracking-tight">Uso de tu ubicación</h2>
        <div className="mt-3 space-y-2 text-sm text-ink">
          <p>
            Somos Cuidadores PV registra tu ubicación GPS <strong>solo mientras te desplazas a un servicio</strong>: desde que
            pulsas «Iniciar desplazamiento» hasta que pulsas «He llegado». Fuera de esos momentos la app no usa tu ubicación.
          </p>
          <p>
            <strong>Para qué:</strong> registrar la hora de salida y de llegada y los kilómetros del trayecto, para controlar
            los tiempos y pagarte el desplazamiento. La oficina verá el punto de salida, el de llegada, el recorrido y los km.
          </p>
          <p>
            Si no das permiso de ubicación, igualmente se registran las horas, pero no los km por GPS. Puedes ejercer tus
            derechos de acceso, rectificación, supresión, limitación y oposición dirigiéndote a la oficina.
          </p>
        </div>
        <div className="mt-5 flex flex-col gap-2 sm:flex-row">
          <Button className="min-h-12 flex-1 rounded-xl!" onClick={onAccept}>He leído el aviso y lo acepto</Button>
          <Button variant="secondary" className="min-h-12 rounded-xl!" onClick={onCancel}>Ahora no</Button>
        </div>
      </div>
    </div>
  )
}
