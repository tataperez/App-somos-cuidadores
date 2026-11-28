import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { agendaApi } from '../api/records'
import type { AgendaItem } from '../api/types'
import { dayLabelMadrid, groupByDay, Section, timeMadrid } from '../components/common'
import { Alert, Button } from '../components/ui'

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

  const respond = async (item: AgendaItem, accept: boolean) => {
    setBusy(item.assignmentId)
    setError(null)
    try {
      if (accept) await agendaApi.accept(item.assignmentId)
      else await agendaApi.reject(item.assignmentId)
      setMessage(accept ? 'Servicio aceptado: ya está en tu agenda.' : 'Propuesta rechazada.')
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo enviar tu respuesta.')
    } finally {
      setBusy(null)
      await load()
    }
  }

  return (
    <>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {offers.length > 0 && (
        <Section title={`Propuestas (${offers.length})`}>
          <p className="mb-2 text-sm text-ink/70">Se asigna a la primera persona que acepta.</p>
          <ul className="divide-y divide-ink/10" aria-label="Propuestas">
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
                  <p>{s.recipientName}{s.phone && <> · <a className="text-pine underline" href={`tel:${s.phone}`}>{s.phone}</a></>}</p>
                  <p className="text-sm">
                    <a className="text-pine underline" href={mapsLink(s.address)} target="_blank" rel="noreferrer">{s.address}</a>
                  </p>
                  {s.instructions && <p className="text-sm"><span className="font-medium">Instrucciones:</span> {s.instructions}</p>}
                  {s.careNotes && <p className="rounded bg-paper p-2 text-sm"><span className="font-medium">Notas de cuidado:</span> {s.careNotes}</p>}
                </li>
              ))}
            </ul>
          </div>
        ))}
      </Section>
    </>
  )
}
