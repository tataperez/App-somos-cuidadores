import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { meApi } from '../api/records'
import type { Worker } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { Section, todayMadrid } from '../components/common'
import { Alert, Button } from '../components/ui'
import AppSetupCard from '../components/AppSetupCard'
import WorkerAgenda from './WorkerAgenda'
import { AbsenceFormCard, AbsenceList, AvailabilityView, QualificationList } from './workers/shared'

/** Pantalla principal del trabajador: su agenda (próximamente), disponibilidad, ausencias y habilitaciones. */
export default function WorkerHomePage() {
  const { user } = useAuth()
  const [me, setMe] = useState<Worker | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [requesting, setRequesting] = useState(false)

  const load = useCallback(async () => {
    try {
      setMe(await meApi.profile())
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cargar tu ficha.')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const today = todayMadrid()
  const upcoming = me?.absences.filter((a) => a.endDate >= today) ?? []

  return (
    <div className="space-y-6">
      <div>
        <h1 className="page-title">Hola, {user?.fullName}</h1>
        <p className="mt-1 text-muted first-letter:uppercase">{new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'Europe/Madrid' }).format(new Date())}</p>
      </div>
      <AppSetupCard />
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}

      {me && <WorkerAgenda />}

      {me && (
        <>
          <Section title="Mis ausencias" actions={!requesting && me.status === 'ACTIVO' && (
            <Button onClick={() => setRequesting(true)}>Solicitar ausencia</Button>
          )}>
            {requesting && (
              <AbsenceFormCard title="Solicitar ausencia" submitLabel="Enviar solicitud" allowPast={false}
                onCancel={() => setRequesting(false)}
                onSubmit={async (a) => {
                  setMe(await meApi.requestAbsence(a))
                  setRequesting(false)
                  setMessage('Solicitud enviada. La oficina te confirmará si se aprueba.')
                }} />
            )}
            <AbsenceList absences={upcoming} empty="No tienes ausencias próximas." actions={(a) =>
              (a.status === 'SOLICITADA' || (a.status === 'APROBADA' && a.startDate > today)) && (
                <Button variant="secondary" onClick={async () => {
                  try {
                    setMe(await meApi.cancelAbsence(a.id))
                    setMessage('Ausencia retirada.')
                  } catch (e) {
                    setError(e instanceof ApiError ? e.message : 'No se pudo retirar.')
                  }
                }}>Retirar</Button>
              )} />
          </Section>

          <Section title="Mi disponibilidad habitual">
            <AvailabilityView slots={me.availability} />
            <p className="mt-2 text-sm text-muted">Si cambia, avisa a la oficina para que la actualice.</p>
          </Section>

          <Section title="Mis habilitaciones">
            <QualificationList items={me.qualifications} />
          </Section>
        </>
      )}
    </div>
  )
}
