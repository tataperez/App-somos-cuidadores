import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { servicesApi } from '../../api/records'
import { ASSIGNMENT_STATUS_LABEL, type AuditEntry, type ServiceDetail } from '../../api/types'
import { dayLabelMadrid, Section, timeMadrid, todayMadrid } from '../../components/common'
import { WorkerPicker } from '../../components/pickers'
import { Alert, Button, SelectField, TextArea, TextField } from '../../components/ui'
import { ServiceStatusBadge, useServiceTypes } from './ServicesPage'

type Panel = 'edit' | 'assign' | 'offer' | 'cancel' | null

const ACTION_LABEL: Record<string, string> = {
  SERVICIO_CREADO: 'Servicio creado',
  SERVICIO_MODIFICADO: 'Servicio modificado',
  SERVICIO_ASIGNADO: 'Asignado',
  SERVICIO_PROPUESTO: 'Propuesto',
  PROPUESTA_ACEPTADA: 'Propuesta aceptada',
  PROPUESTA_RECHAZADA: 'Propuesta rechazada',
  SERVICIO_DESASIGNADO: 'Desasignado',
  PROPUESTAS_RETIRADAS: 'Propuestas retiradas',
  SERVICIO_CANCELADO: 'Cancelado',
}

/** Orden natural de los campos (jsonb no conserva el orden en que se guardaron). */
const FIELD_ORDER = ['personaAtendida', 'trabajador', 'trabajadores', 'tipo', 'inicio', 'fin', 'instrucciones', 'modo', 'motivo']

function describe(changes: Record<string, unknown>): string {
  const rank = (k: string) => (FIELD_ORDER.indexOf(k) === -1 ? FIELD_ORDER.length : FIELD_ORDER.indexOf(k))
  return Object.entries(changes)
    .sort(([a], [b]) => rank(a) - rank(b))
    .filter(([, v]) => v !== null && v !== undefined && v !== '')
    .map(([k, v]) => {
      if (Array.isArray(v)) return `${k}: ${v.join(', ')}`
      if (typeof v === 'object') {
        const pair = v as { antes?: unknown; despues?: unknown }
        return `${k}: ${pair.antes ?? '—'} → ${pair.despues ?? '—'}`
      }
      if (k === 'inicio' || k === 'fin') return `${k}: ${timeMadrid(String(v))}`
      return `${k}: ${String(v)}`
    })
    .join(' · ')
}

export default function ServiceDetailPage() {
  const { id = '' } = useParams()
  const location = useLocation()
  const [service, setService] = useState<ServiceDetail | null>(null)
  const [history, setHistory] = useState<AuditEntry[]>([])
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(
    (location.state as { created?: boolean } | null)?.created ? 'Servicio creado. Asígnalo o propónselo a trabajadores.' : null,
  )
  const [panel, setPanel] = useState<Panel>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      const [s, h] = await Promise.all([servicesApi.get(id), servicesApi.history(id)])
      setService(s)
      setHistory(h)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cargar el servicio.')
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  const run = async (fn: () => Promise<ServiceDetail>, text: string) => {
    setBusy(true)
    setError(null)
    try {
      setService(await fn())
      setHistory(await servicesApi.history(id))
      setMessage(text)
      setPanel(null)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo completar la acción.')
    } finally {
      setBusy(false)
    }
  }

  if (error && !service) return <Alert>{error}</Alert>
  if (!service) return <p>Cargando…</p>

  const s = service
  const active = s.assignments.find((a) => a.status === 'ACTIVA')
  const open = s.assignments.filter((a) => a.status === 'PROPUESTA')
  const editable = s.status !== 'CANCELADO'

  return (
    <div className="space-y-5">
      <Link to="/panel/servicios" className="text-sm text-pine underline">← Volver a servicios</Link>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">{s.typeName} · {s.recipient.fullName}</h1>
        <ServiceStatusBadge status={s.status} />
      </div>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}

      <Section title="Datos del servicio" actions={editable && panel !== 'edit' && (
        <Button variant="secondary" onClick={() => setPanel('edit')}>Editar</Button>
      )}>
        {panel === 'edit' ? (
          <EditForm service={s} busy={busy} onCancel={() => setPanel(null)}
            onSave={(input) => run(() => servicesApi.update(s.id, s.version, input), 'Servicio modificado.')} />
        ) : (
          <dl className="grid gap-x-6 gap-y-2 sm:grid-cols-[auto_1fr]">
            <dt className="text-ink/70">Cuándo</dt>
            <dd>
              {dayLabelMadrid(s.start)}, {timeMadrid(s.start)}–{timeMadrid(s.end)}
              {s.overnight && ' (termina al día siguiente)'} · {Math.round(s.durationMinutes / 6) / 10} h
            </dd>
            <dt className="text-ink/70">Dirección</dt><dd>{s.address}</dd>
            <dt className="text-ink/70">Cliente</dt>
            <dd><Link className="text-pine underline" to={`/panel/clientes/${s.recipient.clientId}`}>{s.recipient.clientName}</Link></dd>
            <dt className="text-ink/70">Teléfono</dt><dd>{s.recipient.phone ?? '—'}</dd>
            <dt className="text-ink/70">Instrucciones</dt><dd className="whitespace-pre-line">{s.instructions ?? '—'}</dd>
            {s.recipient.careNotes && (<><dt className="text-ink/70">Notas de cuidado</dt><dd className="whitespace-pre-line">{s.recipient.careNotes}</dd></>)}
            {s.status === 'CANCELADO' && (<><dt className="text-ink/70">Motivo de cancelación</dt><dd>{s.cancelReason}</dd></>)}
          </dl>
        )}
      </Section>

      <Section title="Asignación">
        {active && <p className="mb-3">Asignado a <span className="font-medium">{active.workerName}</span>{active.source === 'OFERTA' && ' (aceptó la propuesta)'}.</p>}
        {s.status === 'OFERTADO' && <p className="mb-3">Propuesto a {open.map((a) => a.workerName).join(', ')}. Se asignará al primero que acepte.</p>}
        {s.status === 'PENDIENTE' && <p className="mb-3 text-ink/70">Sin asignar.</p>}

        {panel === 'assign' && (
          <WorkerPicker mode="single" serviceId={s.id} submitLabel="Asignar" busy={busy} onCancel={() => setPanel(null)}
            onSubmit={([w]) => run(() => servicesApi.assign(s.id, w), 'Servicio asignado.')} />
        )}
        {panel === 'offer' && (
          <WorkerPicker mode="multi" serviceId={s.id} submitLabel="Enviar propuesta" busy={busy} onCancel={() => setPanel(null)}
            onSubmit={(ids) => run(() => servicesApi.offer(s.id, ids), 'Propuesta enviada. Verán el servicio en su agenda para aceptarlo.')} />
        )}
        {panel === 'cancel' && <CancelForm busy={busy} onCancel={() => setPanel(null)}
          onConfirm={(reason) => run(() => servicesApi.cancel(s.id, reason), 'Servicio cancelado.')} />}

        {panel === null && editable && (
          <div className="flex flex-wrap gap-2">
            {(s.status === 'PENDIENTE' || s.status === 'OFERTADO') && (
              <>
                <Button onClick={() => setPanel('assign')}>Asignar a un trabajador</Button>
                <Button variant="secondary" onClick={() => setPanel('offer')}>
                  {s.status === 'OFERTADO' ? 'Proponer a más trabajadores' : 'Proponer a trabajadores'}
                </Button>
              </>
            )}
            {(s.status === 'ASIGNADO' || s.status === 'OFERTADO') && (
              <Button variant="secondary" disabled={busy}
                onClick={() => run(() => servicesApi.unassign(s.id), s.status === 'ASIGNADO' ? 'Trabajador desasignado.' : 'Propuestas retiradas.')}>
                {s.status === 'ASIGNADO' ? 'Desasignar' : 'Retirar propuestas'}
              </Button>
            )}
            <Button variant="danger" onClick={() => setPanel('cancel')}>Cancelar servicio</Button>
          </div>
        )}

        {s.assignments.length > 0 && (
          <ul className="mt-4 divide-y divide-ink/10 text-sm" aria-label="Asignaciones y propuestas">
            {s.assignments.map((a) => (
              <li key={a.id} className="flex flex-wrap justify-between gap-2 py-2">
                <span>{a.workerName} · {a.source === 'DIRECTA' ? 'asignación directa' : 'propuesta'}{a.responseNote && ` · «${a.responseNote}»`}</span>
                <span className="text-ink/70">{ASSIGNMENT_STATUS_LABEL[a.status]}</span>
              </li>
            ))}
          </ul>
        )}
      </Section>

      <Section title="Historial">
        <ol className="space-y-2 text-sm" aria-label="Historial">
          {history.map((h, i) => (
            <li key={i}>
              <span className="text-ink/60">{new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' }).format(new Date(h.occurredAt))}</span>
              {' · '}<span className="font-medium">{ACTION_LABEL[h.action] ?? h.action}</span>
              {h.actorLabel && <span className="text-ink/60"> por {h.actorLabel}</span>}
              {Object.keys(h.changes).length > 0 && <span className="block text-ink/70">{describe(h.changes)}</span>}
            </li>
          ))}
        </ol>
      </Section>
    </div>
  )
}

function EditForm({ service, busy, onSave, onCancel }: {
  service: ServiceDetail
  busy: boolean
  onSave: (input: { careRecipientId: string; serviceTypeId: string; date: string; startTime: string; endTime: string; instructions?: string }) => void
  onCancel: () => void
}) {
  const types = useServiceTypes()
  const [typeId, setTypeId] = useState(service.serviceTypeId)
  const [date, setDate] = useState(service.date)
  const [startTime, setStartTime] = useState(service.startTime.slice(0, 5))
  const [endTime, setEndTime] = useState(service.endTime.slice(0, 5))
  const [instructions, setInstructions] = useState(service.instructions ?? '')
  const submit = (e: FormEvent) => {
    e.preventDefault()
    onSave({ careRecipientId: service.recipient.id, serviceTypeId: typeId, date, startTime, endTime,
      instructions: instructions || undefined })
  }
  return (
    <form onSubmit={submit} aria-label="Editar servicio" className="grid gap-4 sm:grid-cols-2">
      <SelectField label="Tipo de servicio" className="sm:col-span-2" value={typeId} onChange={(e) => setTypeId(e.target.value)}>
        {!types.some((t) => t.id === typeId) && <option value={typeId}>{service.typeName}</option>}
        {types.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
      </SelectField>
      <TextField label="Día" type="date" min={todayMadrid()} value={date} onChange={(e) => setDate(e.target.value)} />
      <div className="grid grid-cols-2 gap-3">
        <TextField label="Desde" type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
        <TextField label="Hasta" type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)}
          hint={endTime < startTime ? 'Termina al día siguiente' : undefined} />
      </div>
      <TextArea label="Instrucciones para el trabajador" className="sm:col-span-2" value={instructions}
        onChange={(e) => setInstructions(e.target.value)} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function CancelForm({ busy, onConfirm, onCancel }: { busy: boolean; onConfirm: (reason: string) => void; onCancel: () => void }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | undefined>()
  return (
    <form aria-label="Cancelar servicio" className="mb-3 space-y-3 rounded-md border border-alert/30 p-4"
      onSubmit={(e) => {
        e.preventDefault()
        if (!reason.trim()) {
          setError('Indica el motivo de la cancelación')
          return
        }
        onConfirm(reason.trim())
      }}>
      <p className="text-sm">El servicio no se borra: queda como cancelado en el historial y desaparece de la agenda del trabajador.</p>
      <TextField label="Motivo" value={reason} error={error} onChange={(e) => setReason(e.target.value)} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" variant="danger" disabled={busy}>Confirmar cancelación</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Volver</Button>
      </div>
    </form>
  )
}
