import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { servicesApi } from '../../api/records'
import type { ConflictItem } from '../../api/types'
import { addDays, dayLabelMadrid, timeMadrid, todayMadrid } from '../../components/common'
import { Alert } from '../../components/ui'

/**
 * Servicios ya asignados cuyo trabajador no puede hacerlos (p. ej. una baja registrada después de asignarlos).
 * Hay que reasignarlos: desde la ficha del servicio, «Desasignar» y asignar a otra persona.
 */
export default function ConflictsPage() {
  const [items, setItems] = useState<ConflictItem[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const from = todayMadrid()
  const to = addDays(from, 30)

  useEffect(() => {
    servicesApi.conflicts(from, to).then(setItems)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los conflictos.'))
  }, [from, to])

  return (
    <div className="space-y-5">
      <Link to="/panel/servicios" className="text-sm text-pine underline">← Volver a servicios</Link>
      <h1 className="text-2xl font-semibold">Conflictos de agenda</h1>
      <p className="text-ink/70">Servicios asignados de los próximos 30 días que su trabajador ya no puede hacer.</p>
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && (
        <p className="rounded-md border border-ink/10 bg-white p-4 text-pine">No hay conflictos. ✔</p>
      )}
      {items && items.length > 0 && (
        <ul className="space-y-3" aria-label="Conflictos">
          {items.map((c) => (
            <li key={c.serviceId} className="rounded-md border border-alert/30 bg-white p-4">
              <Link to={`/panel/servicios/${c.serviceId}`} className="font-medium text-pine underline">
                {dayLabelMadrid(c.start)}, {timeMadrid(c.start)}–{timeMadrid(c.end)} · {c.typeName} · {c.recipientName}
              </Link>
              <p className="mt-1">Asignado a <span className="font-medium">{c.workerName}</span>:</p>
              <ul className="ml-5 list-disc text-alert">
                {c.reasons.map((r, i) => <li key={i}>{r}</li>)}
              </ul>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
