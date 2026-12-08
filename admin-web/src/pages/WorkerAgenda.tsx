import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import { agendaApi } from '../api/records'
import type { AgendaItem } from '../api/types'
import { dayLabelMadrid, groupByDay, Section, timeMadrid } from '../components/common'
import { Alert, Button, TextField } from '../components/ui'

const HOUR = 60 * 60 * 1000

/** Qué puede hacer el trabajador con el servicio ahora mismo (la entrada se abre una hora antes). */
type Stage = 'pronto' | 'entrada' | 'en-curso' | 'realizado' | 'avisar'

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
  const [services, setServices] = useState<AgendaItem[] | null>(null)
  const [offers, setOffers] = useState<AgendaItem[]>([])
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const [closing, setClosing] = useState<string | null>(null)
  // Reloj de la pantalla: el botón de fichar aparece solo cuando llega la hora, sin recargar
  const [now, setNow] = useState(() => Date.now())

  const load = useCallback(async () => {
    try {
      const [s, o] = await Promise.all([agendaApi.services(), agendaApi.offers()])
      setServices(s)
      setOffers(o)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cargar tu agenda.')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  useEffect(() => {
    const t = window.setInterval(() => {
      setNow(Date.now())
      void load() // los servicios disponibles cambian cuando otra persona acepta
    }, 60_000)
    return () => window.clearInterval(t)
  }, [load])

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

  const clock = async (s: AgendaItem, action: 'in' | 'out', body: { note?: string; serviceKm?: number } = {}) => {
    setBusy(s.serviceId)
    setError(null)
    try {
      const updated = action === 'in' ? await agendaApi.checkIn(s.serviceId) : await agendaApi.checkOut(s.serviceId, body)
      setServices((list) => (list ?? []).map((x) => (x.serviceId === updated.serviceId ? updated : x)))
      setMessage(action === 'in' ? `Entrada fichada a las ${timeMadrid(updated.actualStart ?? '')}.`
        : `Salida fichada a las ${timeMadrid(updated.actualEnd ?? '')}. ¡Gracias!`)
      setClosing(null)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo fichar. Inténtalo de nuevo.')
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
  item: AgendaItem
  stage: Stage
  busy: boolean
  closing: boolean
  onCheckIn: () => void
  onStartClosing: () => void
  onCancelClosing: () => void
  onCheckOut: (body: { note?: string; serviceKm?: number }) => void
}) {
  if (stage === 'realizado') {
    return (
      <p className="text-sm text-emerald-800">
        Realizado{item.actualStart && item.actualEnd && `: ${timeMadrid(item.actualStart)}–${timeMadrid(item.actualEnd)}`}
      </p>
    )
  }
  if (stage === 'pronto') return null
  if (stage === 'avisar') {
    return <p className="text-sm text-amber-900">No fichaste este servicio. Avisa a la oficina para que registre las horas.</p>
  }
  if (stage === 'entrada') {
    return <div className="pt-1"><Button disabled={busy} onClick={onCheckIn}>Fichar entrada</Button></div>
  }
  return (
    <div className="space-y-2 pt-1">
      <p className="text-sm font-medium text-brand">En curso desde las {timeMadrid(item.actualStart ?? '')}</p>
      {closing ? <CheckOutForm busy={busy} onCancel={onCancelClosing} onSubmit={onCheckOut} />
        : <Button disabled={busy} onClick={onStartClosing}>Fichar salida</Button>}
    </div>
  )
}

function CheckOutForm({ busy, onSubmit, onCancel }: {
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
    <form onSubmit={submit} aria-label="Fichar salida" className="grid gap-3 rounded-md border border-ink/10 p-3 sm:grid-cols-2">
      <TextField label="Km con la persona (opcional)" inputMode="decimal" value={serviceKm} error={error}
        hint="Solo si la acompañaste o hiciste recados en coche" onChange={(e) => setServiceKm(e.target.value)} />
      <TextField label="Nota (opcional)" value={note} onChange={(e) => setNote(e.target.value)} />
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button type="submit" disabled={busy}>Confirmar salida</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Volver</Button>
      </div>
    </form>
  )
}
