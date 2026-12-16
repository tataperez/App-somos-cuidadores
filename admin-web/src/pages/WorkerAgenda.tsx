import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import { agendaApi } from '../api/records'
import type { AgendaItem } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { dayLabelMadrid, groupByDay, Section, timeMadrid } from '../components/common'
import { Alert, Button, TextField } from '../components/ui'
import { enqueueClock, flushClocks, isOffline, pendingClocks, type ClockAction, type PendingClock } from '../lib/offlineClock'

const HOUR = 60 * 60 * 1000

/** Qué puede hacer el trabajador con el servicio ahora mismo (la entrada se abre una hora antes). */
type Stage = 'pronto' | 'entrada' | 'en-curso' | 'realizado' | 'avisar'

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
  const end = new Date(s.end).getTime()
  if (now < start - HOUR) return 'pronto'
  return now < end ? 'entrada' : 'avisar'
}

function mapsLink(address: string) {
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(address)}`
}

/** Agenda del trabajador: propuestas pendientes de respuesta y servicios asignados de los próximos 30 días. */
export default function WorkerAgenda() {
  const { user } = useAuth()
  const userId = user?.id ?? ''
  const [services, setServices] = useState<Item[] | null>(null)
  const [offers, setOffers] = useState<AgendaItem[]>([])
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

  /** Envía los fichajes guardados sin conexión (al abrir, al volver la conexión y cada minuto). */
  const sync = useCallback(async () => {
    if (!userId || flushing.current || pendingClocks(userId).length === 0) return
    flushing.current = true
    try {
      const r = await flushClocks(userId, (p) => p.action === 'in'
        ? agendaApi.checkIn(p.serviceId, p.occurredAt)
        : agendaApi.checkOut(p.serviceId, { ...p.body, occurredAt: p.occurredAt }))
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

  useEffect(() => {
    const t = window.setInterval(() => {
      setNow(Date.now())
      void load().then(() => sync()) // los servicios disponibles cambian cuando otra persona acepta
    }, 60_000)
    return () => window.clearInterval(t)
  }, [load, sync])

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

  const clock = async (s: AgendaItem, action: ClockAction, body: { note?: string; serviceKm?: number } = {}) => {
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
      setMessage(action === 'in' ? `Entrada fichada a las ${timeMadrid(updated.actualStart ?? '')}.`
        : `Servicio finalizado a las ${timeMadrid(updated.actualEnd ?? '')}. Hemos avisado a la oficina. ¡Gracias!`)
      setClosing(null)
    } catch (e) {
      if (isOffline(e) && userId && enqueueClock(userId, { serviceId: s.serviceId, action, occurredAt: pressedAt, body })) {
        setServices((list) => withPending((list ?? []).map((x) => ({ ...x, pendingSync: undefined })), pendingClocks(userId)))
        setMessage(`Sin conexión: hemos guardado ${action === 'in' ? 'la entrada' : 'la finalización'} de las ${timeMadrid(pressedAt)} `
          + 'en este móvil. Se enviará sola en cuanto vuelva la conexión.')
        setClosing(null)
      } else if (e instanceof ApiError && (e.code === 'salida-ya-fichada' || e.code === 'entrada-ya-fichada')) {
        setMessage(action === 'out' ? 'Este servicio ya estaba finalizado.' : 'La entrada ya estaba fichada.')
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
      {offers.length > 0 && (
        <Section title={`Servicios disponibles (${offers.length})`}>
          <p className="mb-2 text-sm text-ink/70">Se asigna a la primera persona que acepta.</p>
          <ul className="divide-y divide-ink/10" aria-label="Servicios disponibles">
            {offers.map((o) => (
              <li key={o.assignmentId} className="flex flex-wrap items-center justify-between gap-3 py-3">
                <div className="min-w-0">
                  <p className="font-medium">{dayLabelMadrid(o.start)}, {timeMadrid(o.start)}–{timeMadrid(o.end)}</p>
                  <p className="text-sm text-ink/70">{o.typeName} · {o.recipientName} · {o.address}</p>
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
                  <p className="font-medium">{timeMadrid(s.start)}–{timeMadrid(s.end)} · {s.typeName}</p>
                  <p>{s.recipientName}{s.phone && <> · <a className="text-brand underline" href={`tel:${s.phone}`}>{s.phone}</a></>}</p>
                  <p className="text-sm">
                    <a className="text-brand underline" href={mapsLink(s.address)} target="_blank" rel="noreferrer">{s.address}</a>
                  </p>
                  {s.instructions && <p className="text-sm"><span className="font-medium">Instrucciones:</span> {s.instructions}</p>}
                  {s.careNotes && <p className="rounded bg-paper p-2 text-sm"><span className="font-medium">Notas de cuidado:</span> {s.careNotes}</p>}
                  <ClockControls item={s} stage={stage(s, now)} busy={busy !== null} closing={closing === s.serviceId}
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

function ClockControls({ item, stage, busy, closing, onCheckIn, onStartClosing, onCancelClosing, onCheckOut }: {
  item: Item
  stage: Stage
  busy: boolean
  closing: boolean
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
  if (stage === 'realizado') {
    const d = duration(item.actualStart, item.actualEnd)
    return (
      <div className="space-y-1 pt-1">
        <p className="text-sm font-semibold text-ok">
          Finalizado{item.actualStart && item.actualEnd && `: ${timeMadrid(item.actualStart)}–${timeMadrid(item.actualEnd)}`}
          {d && <span className="font-normal text-muted"> · {d}</span>}
        </p>
        {pendingNote}
      </div>
    )
  }
  if (stage === 'pronto') return null
  if (stage === 'avisar') {
    return <p className="text-sm text-amber-900">No fichaste este servicio. Avisa a la oficina para que registre las horas.</p>
  }
  if (stage === 'entrada') {
    return <div className="pt-1"><Button className="min-h-12 w-full sm:w-auto" disabled={busy} onClick={onCheckIn}>Fichar entrada</Button></div>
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
