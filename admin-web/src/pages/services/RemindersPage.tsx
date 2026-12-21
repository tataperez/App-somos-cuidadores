import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { remindersApi } from '../../api/records'
import type { TransferReminder } from '../../api/types'
import { dayLabelMadrid, timeMadrid } from '../../components/common'
import { Alert } from '../../components/ui'

const STATUS: Record<TransferReminder['status'], { label: string; tone: string }> = {
  ENVIADO: { label: 'Recordatorio enviado', tone: 'bg-ok/10 text-ok' },
  PROGRAMADO: { label: 'Se enviará', tone: 'bg-brand-soft text-brand' },
  SIN_TRABAJADOR: { label: 'Sin trabajador asignado', tone: 'bg-alert/10 text-alert' },
}

/**
 * Recordatorios de los traslados de las próximas dos semanas: la tarde anterior (18:00) el trabajador recibe en la app
 * la fecha, la hora y el lugar de recogida, el destino y los datos del cliente. Aquí la oficina ve cuáles han salido,
 * cuáles saldrán y cuáles no pueden salir porque el traslado aún no tiene trabajador.
 */
export default function RemindersPage() {
  const [items, setItems] = useState<TransferReminder[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    remindersApi.transfers(14).then(setItems)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los recordatorios.'))
  }, [])

  return (
    <div className="space-y-5">
      <Link to="/panel/servicios" className="text-sm text-brand underline">← Volver a servicios</Link>
      <h1 className="text-2xl font-semibold">Recordatorios de traslados</h1>
      <p className="text-ink/70">
        La víspera de cada traslado, a partir de las 18:00, el trabajador recibe un aviso en la app con la hora y el lugar
        de recogida, el destino y los datos del cliente. Si el traslado cambia de hora o se cancela, el aviso se actualiza.
      </p>
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && (
        <p className="rounded-md border border-ink/10 bg-white p-4 text-ink/70">No hay traslados en los próximos 14 días.</p>
      )}
      {items && items.length > 0 && (
        <ul className="space-y-3" aria-label="Recordatorios de traslados">
          {items.map((r) => (
            <li key={r.serviceId} className="rounded-md border border-ink/10 bg-white p-4">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <Link to={`/panel/servicios/${r.serviceId}`} className="font-medium text-brand underline">
                  {dayLabelMadrid(r.start)}, recogida a las {timeMadrid(r.start)} · {r.recipientName}
                </Link>
                <span className={`rounded-full px-2.5 py-0.5 text-sm font-medium ${STATUS[r.status].tone}`}>{STATUS[r.status].label}</span>
              </div>
              <p className="mt-1 text-sm">Recogida: {r.address}</p>
              <p className="text-sm">Destino: {r.destination ?? <span className="text-alert">sin indicar</span>}</p>
              <p className="text-sm text-ink/70">
                {r.clientName} · {r.workerName ?? 'sin trabajador'}
                {r.status === 'ENVIADO' && r.sentAt && ` · enviado el ${dayLabelMadrid(r.sentAt)} a las ${timeMadrid(r.sentAt)}`}
                {r.status !== 'ENVIADO' && ` · ${r.status === 'PROGRAMADO' ? 'se enviará' : 'saldría'} el ${dayLabelMadrid(r.sendAt)} a las ${timeMadrid(r.sendAt)}`}
              </p>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
