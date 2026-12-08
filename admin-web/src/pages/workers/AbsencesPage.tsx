import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { absencesApi } from '../../api/records'
import type { Absence } from '../../api/types'
import { Alert, Button } from '../../components/ui'
import { AbsenceList } from './shared'

/** Bandeja de solicitudes de ausencia pendientes de decisión. */
export default function AbsencesPage() {
  const [items, setItems] = useState<Absence[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setItems(await absencesApi.pending())
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar las solicitudes.')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const decide = async (fn: () => Promise<Absence>, text: string) => {
    try {
      const a = await fn()
      setMessage(`${text}: ${a.workerName}.`)
      setError(null)
      await load()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar la decisión.')
    }
  }

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold">Ausencias pendientes</h1>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && (
        <p className="rounded-md border border-ink/10 bg-white p-4 text-ink/70">No hay solicitudes pendientes.</p>
      )}
      {items && items.length > 0 && (
        <ul className="space-y-3">
          {items.map((a) => (
            <li key={a.id} className="rounded-md border border-ink/10 bg-white px-4">
              <p className="pt-3 font-medium">
                <Link to={`/panel/trabajadores/${a.workerId}`} className="text-brand underline">{a.workerName}</Link>
              </p>
              <AbsenceList absences={[a]} empty="" actions={(x) => (
                <>
                  <Button onClick={() => void decide(() => absencesApi.approve(x.id), 'Aprobada')}>Aprobar</Button>
                  <Button variant="danger" onClick={() => void decide(() => absencesApi.reject(x.id), 'Rechazada')}>
                    Rechazar
                  </Button>
                </>
              )} />
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
