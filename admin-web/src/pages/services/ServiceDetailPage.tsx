import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { mileageApi, servicesApi, type ExecutionInput, type ServiceInput } from '../../api/records'
import { ASSIGNMENT_STATUS_LABEL, type AuditEntry, type MileageRecord, type ServiceDetail, type ServiceTravel } from '../../api/types'
import { dayKeyMadrid, dayLabelMadrid, Section, timeMadrid, todayMadrid } from '../../components/common'
import MileageList from '../mileage/MileageList'
import ServiceBillingSection from '../billing/ServiceBillingSection'
import { useAuth } from '../../auth/AuthProvider'
import { WorkerPicker } from '../../components/pickers'
import { Alert, Button, SelectField, TextArea, TextField } from '../../components/ui'
import { directionsLink, pointLink } from '../../lib/geo'
import { ServiceStatusBadge, useServiceTypes } from './ServicesPage'

type Panel = 'edit' | 'assign' | 'offer' | 'cancel' | 'hours' | null

const ACTION_LABEL: Record<string, string> = {
  SERVICIO_CREADO: 'Servicio creado',
  SERVICIO_MODIFICADO: 'Servicio modificado',
  SERVICIO_ASIGNADO: 'Asignado',
  SERVICIO_PROPUESTO: 'Ofrecido a trabajadores',
  SERVICIO_PUBLICADO: 'Publicado a los trabajadores disponibles',
  PROPUESTA_ACEPTADA: 'Propuesta aceptada',
  PROPUESTA_RECHAZADA: 'Propuesta rechazada',
  SERVICIO_DESASIGNADO: 'Desasignado',
  PROPUESTAS_RETIRADAS: 'Propuestas retiradas',
  SERVICIO_CANCELADO: 'Cancelado',
  ENTRADA_FICHADA: 'Entrada fichada',
  SALIDA_FICHADA: 'Salida fichada',
  HORAS_REALES_REGISTRADAS: 'Horas reales registradas',
  HORAS_REALES_CORREGIDAS: 'Horas reales corregidas',
  DESPLAZAMIENTO_INICIADO: 'Desplazamiento iniciado',
  LLEGADA_REGISTRADA: 'Llegada al punto de recogida',
}

/** Orden natural de los campos (jsonb no conserva el orden en que se guardaron). */
const FIELD_ORDER = ['personaAtendida', 'trabajador', 'trabajadores', 'trabajadoresAvisados', 'descartadosPorAgenda', 'tipo', 'inicio', 'fin',
  'finAbierto', 'entrada', 'salida', 'llegada', 'minutosReales', 'minutosDesplazamiento', 'kmGps', 'tramosSinGps', 'ubicacion', 'kmDurante',
  'instrucciones', 'modo', 'nota', 'motivo']
const TIME_FIELDS = ['inicio', 'fin', 'entrada', 'salida', 'llegada', 'sinConexionRecibidaA']

function describe(changes: Record<string, unknown>): string {
  const rank = (k: string) => (FIELD_ORDER.indexOf(k) === -1 ? FIELD_ORDER.length : FIELD_ORDER.indexOf(k))
  return Object.entries(changes)
    .sort(([a], [b]) => rank(a) - rank(b))
    .filter(([, v]) => v !== null && v !== undefined && v !== '')
    .map(([k, v]) => {
      if (Array.isArray(v)) return `${k}: ${v.join(', ')}`
      if (typeof v === 'object') {
        const pair = v as { antes?: unknown; despues?: unknown }
        const fmt = (x: unknown) => (x === null || x === undefined ? '—' : TIME_FIELDS.includes(k) ? timeMadrid(String(x)) : String(x))
        return `${k}: ${fmt(pair.antes)} → ${fmt(pair.despues)}`
      }
      if (TIME_FIELDS.includes(k)) return `${k}: ${timeMadrid(String(v))}`
      return `${k}: ${String(v)}`
    })
    .join(' · ')
}

/** Los km son complementarios: si no se pueden cargar, la ficha del servicio se muestra igualmente. */
const loadMileage = (serviceId: string) => mileageApi.search({ serviceId }).catch(() => [] as MileageRecord[])

export default function ServiceDetailPage() {
  const { id = '' } = useParams()
  const location = useLocation()
  const [service, setService] = useState<ServiceDetail | null>(null)
  const [history, setHistory] = useState<AuditEntry[]>([])
  const [mileage, setMileage] = useState<MileageRecord[]>([])
  const { can } = useAuth()
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(
    (location.state as { created?: boolean } | null)?.created ? 'Servicio creado. Asígnalo o propónselo a trabajadores.' : null,
  )
  const [panel, setPanel] = useState<Panel>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      const [s, h, m] = await Promise.all([servicesApi.get(id), servicesApi.history(id), loadMileage(id)])
      setService(s)
      setHistory(h)
      setMileage(m)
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
      const [h, m] = await Promise.all([servicesApi.history(id), loadMileage(id)])
      setHistory(h)
      setMileage(m)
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
  const current = s.assignments.filter((a) => a.status !== 'RETIRADA')
  const withdrawn = s.assignments.filter((a) => a.status === 'RETIRADA')
  const open = s.assignments.filter((a) => a.status === 'PROPUESTA')
  // Con horas reales (aunque sea solo la entrada) ya no se reprograma, desasigna ni cancela
  const editable = s.status !== 'CANCELADO' && s.status !== 'REALIZADO' && !s.execution
  const started = new Date(s.start).getTime() <= Date.now()
  const showHours = !!s.execution || s.status === 'REALIZADO' || (s.status === 'ASIGNADO' && started)

  return (
    <div className="space-y-5">
      <Link to="/panel/servicios" className="text-sm text-brand underline">← Volver a servicios</Link>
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
            <dd><Link className="text-brand underline" to={`/panel/clientes/${s.recipient.clientId}`}>{s.recipient.clientName}</Link></dd>
            <dt className="text-ink/70">Teléfono</dt><dd>{s.recipient.phone ?? '—'}</dd>
            <dt className="text-ink/70">Instrucciones</dt><dd className="whitespace-pre-line">{s.instructions ?? '—'}</dd>
            {s.recipient.careNotes && (<><dt className="text-ink/70">Notas de cuidado</dt><dd className="whitespace-pre-line">{s.recipient.careNotes}</dd></>)}
            {s.status === 'CANCELADO' && (<><dt className="text-ink/70">Motivo de cancelación</dt><dd>{s.cancelReason}</dd></>)}
          </dl>
        )}
      </Section>

      <Section title="Asignación">
        {active && (
          <p className="mb-3" aria-label="Trabajador asignado">
            Asignado a <span className="font-medium">{active.workerName}</span>
            {active.source === 'OFERTA' && active.respondedAt
              ? `: aceptó el servicio el ${when(active.respondedAt)}.`
              : `: asignado por la oficina el ${when(active.createdAt)}.`}
          </p>
        )}
        {s.status === 'OFERTADO' && (
          <p className="mb-3">
            Disponible: ofrecido a {open.length === 1 ? '1 trabajador' : `${open.length} trabajadores`}
            {' '}({open.slice(0, 5).map((a) => a.workerName).join(', ')}{open.length > 5 ? '…' : ''}).
            {' '}Se asignará al primero que lo acepte.
          </p>
        )}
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
                <Button disabled={busy} onClick={() => run(() => servicesApi.publish(s.id),
                  'Publicado: los trabajadores disponibles han recibido un aviso. Se asignará al primero que lo acepte.')}>
                  Publicar a todos los disponibles
                </Button>
                <Button variant="secondary" onClick={() => setPanel('assign')}>Asignar a un trabajador</Button>
                <Button variant="secondary" onClick={() => setPanel('offer')}>
                  {s.status === 'OFERTADO' ? 'Ofrecer a más trabajadores' : 'Ofrecer a trabajadores concretos'}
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

        {current.length > 0 && <AssignmentList items={current} label="Asignaciones y propuestas" />}
        {withdrawn.length > 0 && (
          // Al publicar a todos, las propuestas retiradas pueden ser decenas: se pliegan
          <details className="mt-3 text-sm">
            <summary className="cursor-pointer text-ink/70">
              {withdrawn.length === 1 ? '1 propuesta retirada' : `${withdrawn.length} propuestas retiradas`}
            </summary>
            <AssignmentList items={withdrawn} label="Propuestas retiradas" />
          </details>
        )}
      </Section>

      {s.travel && <TravelSection travel={s.travel} address={s.address} />}

      {showHours && (
        <Section title="Horas reales" actions={panel !== 'hours' && (s.status === 'ASIGNADO' || s.status === 'REALIZADO') && (
          <Button variant="secondary" onClick={() => setPanel('hours')}>
            {s.execution?.actualEnd ? 'Corregir horas' : 'Registrar horas'}
          </Button>
        )}>
          {panel === 'hours' ? (
            <HoursForm service={s} busy={busy} onCancel={() => setPanel(null)}
              onSave={(input) => run(() => servicesApi.recordExecution(s.id, input), 'Horas reales guardadas.')} />
          ) : s.execution ? (
            <dl className="grid gap-x-6 gap-y-2 sm:grid-cols-[auto_1fr]">
              <dt className="text-ink/70">Programado</dt>
              <dd>{s.endOpen
                ? `Recogida a las ${timeMadrid(s.start)} · fin abierto (≈ ${hours(s.durationMinutes)} estimadas para planificar)`
                : `Recogida a las ${timeMadrid(s.start)} · fin previsto ${timeMadrid(s.end)} · ${hours(s.durationMinutes)}`}</dd>
              <dt className="text-ink/70">Real</dt>
              <dd>
                {timeMadrid(s.execution.actualStart)}–{s.execution.actualEnd ? timeMadrid(s.execution.actualEnd) : 'en curso'}
                {s.execution.actualMinutes !== undefined && ` · ${hours(s.execution.actualMinutes)}`}
                {s.execution.differenceMinutes !== undefined && s.execution.differenceMinutes !== 0 && (
                  <span className="text-ink/70"> ({s.execution.differenceMinutes > 0 ? '+' : '−'}{Math.abs(s.execution.differenceMinutes)} min)</span>
                )}
              </dd>
              {(s.execution.startSyncedAt || s.execution.endSyncedAt) && (
                <>
                  <dt className="text-ink/70">Sin conexión</dt>
                  <dd className="text-warn">
                    {s.execution.startSyncedAt && `Entrada guardada en el móvil y recibida a las ${timeMadrid(s.execution.startSyncedAt)}. `}
                    {s.execution.endSyncedAt && `Finalización guardada en el móvil y recibida a las ${timeMadrid(s.execution.endSyncedAt)}. `}
                    La hora es la del móvil; revísala si no cuadra.
                  </dd>
                </>
              )}
              {s.status === 'ASIGNADO' && !s.execution.actualEnd && new Date(s.end).getTime() < Date.now() && (
                <>
                  <dt className="text-ink/70">Aviso</dt>
                  <dd className="font-medium text-warn">
                    Ya debería haber terminado y el trabajador no lo ha finalizado. No se cierra solo: confirma la hora real y regístrala.
                  </dd>
                </>
              )}
              <dt className="text-ink/70">Registrado por</dt>
              <dd>
                {s.execution.startSource === 'TRABAJADOR' ? 'Entrada fichada por el trabajador' : 'Entrada registrada por la oficina'}
                {s.execution.endSource && (s.execution.endSource === 'TRABAJADOR' ? ' · salida fichada por el trabajador' : ' · salida registrada por la oficina')}
              </dd>
              {s.execution.note && (<><dt className="text-ink/70">Nota</dt><dd>{s.execution.note}</dd></>)}
            </dl>
          ) : (
            <p className="text-ink/70">El trabajador aún no ha fichado. Si lo hizo en papel, registra las horas.</p>
          )}
        </Section>
      )}

      {(mileage.length > 0 || s.status === 'REALIZADO') && (
        <Section title="Kilómetros">
          <MileageList records={mileage} onChanged={(u) => setMileage((ms) => ms.map((m) => (m.id === u.id ? u : m)))} />
        </Section>
      )}

      {s.status === 'REALIZADO' && can('LIQUIDACIONES_GESTIONAR') && (
        <ServiceBillingSection serviceId={s.id}
          refreshKey={`${s.version}-${mileage.map((m) => `${m.id}:${m.version}`).join(',')}`} />
      )}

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
  onSave: (input: ServiceInput) => void
  onCancel: () => void
}) {
  const types = useServiceTypes()
  const [typeId, setTypeId] = useState(service.serviceTypeId)
  const [date, setDate] = useState(service.date)
  const [startTime, setStartTime] = useState(service.startTime.slice(0, 5))
  const [endTime, setEndTime] = useState(service.endTime.slice(0, 5))
  const [endOpen, setEndOpen] = useState(!!service.endOpen)
  const [estimate, setEstimate] = useState(String(service.endOpen ? service.durationMinutes : 120))
  const [instructions, setInstructions] = useState(service.instructions ?? '')
  const submit = (e: FormEvent) => {
    e.preventDefault()
    onSave({ careRecipientId: service.recipient.id, serviceTypeId: typeId, date, startTime,
      ...(endOpen ? { estimatedMinutes: Number(estimate) } : { endTime }),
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
        {endOpen ? (
          <SelectField label="Duración estimada" value={estimate} onChange={(e) => setEstimate(e.target.value)}>
            {[...new Set([60, 90, 120, 180, 240, 300, 360, 480, 600, 720, Number(estimate)])].sort((a, b) => a - b).map((m) => (
              <option key={m} value={m}>{m % 60 === 0 ? `${m / 60} h` : `${Math.floor(m / 60)} h ${m % 60} min`}</option>
            ))}
          </SelectField>
        ) : (
          <TextField label="Hasta" type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)}
            hint={endTime < startTime ? 'Termina al día siguiente' : undefined} />
        )}
      </div>
      <label className="flex min-h-11 cursor-pointer items-start gap-3 rounded-xl border border-line bg-white p-3 sm:col-span-2">
        <input type="checkbox" className="mt-1 h-5 w-5 shrink-0 accent-brand" checked={endOpen}
          onChange={(e) => setEndOpen(e.target.checked)} />
        <span>
          <span className="block font-medium">No se sabe a qué hora terminará</span>
          <span className="block text-sm text-muted">La marca la trabajadora al finalizar; la estimación solo sirve para planificar.</span>
        </span>
      </label>
      <TextArea label="Instrucciones para el trabajador" className="sm:col-span-2" value={instructions}
        onChange={(e) => setInstructions(e.target.value)} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function AssignmentList({ items, label }: { items: ServiceDetail['assignments']; label: string }) {
  return (
    <ul className="mt-4 divide-y divide-ink/10 text-sm" aria-label={label}>
      {items.map((a) => (
        <li key={a.id} className="flex flex-wrap justify-between gap-2 py-2">
          <span>{a.workerName} · {a.source === 'DIRECTA' ? 'asignación directa' : 'propuesta'}{a.responseNote && ` · «${a.responseNote}»`}</span>
          <span className="text-ink/70">{ASSIGNMENT_STATUS_LABEL[a.status]}</span>
        </li>
      ))}
    </ul>
  )
}

/** "1/12/26, 10:05" en Europe/Madrid. */
function when(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })
    .format(new Date(iso))
}

function hours(minutes: number): string {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

function HoursForm({ service, busy, onSave, onCancel }: {
  service: ServiceDetail
  busy: boolean
  onSave: (input: ExecutionInput) => void
  onCancel: () => void
}) {
  const e = service.execution
  const [date, setDate] = useState(e ? dayKeyMadrid(e.actualStart) : service.date)
  const [startTime, setStartTime] = useState(timeMadrid(e?.actualStart ?? service.start))
  const [endTime, setEndTime] = useState(timeMadrid(e?.actualEnd ?? service.end))
  const [serviceKm, setServiceKm] = useState('')
  const [note, setNote] = useState(e?.note ?? '')
  const [reason, setReason] = useState('')
  const [errors, setErrors] = useState<{ km?: string; reason?: string }>({})
  const submit = (ev: FormEvent) => {
    ev.preventDefault()
    const kmValue = serviceKm.trim() === '' ? undefined : Number(serviceKm.replace(',', '.'))
    const next: typeof errors = {}
    if (kmValue !== undefined && (Number.isNaN(kmValue) || kmValue < 0 || kmValue > 2000)) next.km = 'Entre 0 y 2000 km'
    if (!reason.trim()) next.reason = 'Indica el motivo'
    setErrors(next)
    if (next.km || next.reason) return
    onSave({ date, startTime, endTime, reason: reason.trim(), note: note.trim() || undefined, serviceKm: kmValue })
  }
  return (
    <form onSubmit={submit} aria-label="Horas reales" className="grid gap-4 sm:grid-cols-2">
      <TextField label="Día de entrada" type="date" max={todayMadrid()} value={date} onChange={(ev) => setDate(ev.target.value)} />
      <div className="grid grid-cols-2 gap-3">
        <TextField label="Entrada" type="time" value={startTime} onChange={(ev) => setStartTime(ev.target.value)} />
        <TextField label="Salida" type="time" value={endTime} onChange={(ev) => setEndTime(ev.target.value)}
          hint={endTime < startTime ? 'Sale al día siguiente' : undefined} />
      </div>
      <TextField label="Km durante el servicio (opcional)" inputMode="decimal" value={serviceKm} error={errors.km}
        hint="Acompañamientos o recados con la persona atendida" onChange={(ev) => setServiceKm(ev.target.value)} />
      <TextField label="Nota (opcional)" value={note} onChange={(ev) => setNote(ev.target.value)} />
      <TextField label="Motivo" className="sm:col-span-2" value={reason} error={errors.reason}
        hint="Queda en el historial, p. ej. «Olvidó fichar» o «Parte en papel»" onChange={(ev) => setReason(ev.target.value)} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar horas</Button>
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

/** Desplazamiento registrado por la trabajadora. Los km GPS son un control: se paga la distancia de la ruta. */
function TravelSection({ travel: t, address }: { travel: ServiceTravel; address: string }) {
  const km = t.gpsKm.toLocaleString('es-ES', { maximumFractionDigits: 1, minimumFractionDigits: 1 })
  return (
    <Section title="Desplazamiento">
      <dl className="grid gap-x-6 gap-y-2 sm:grid-cols-[auto_1fr]">
        <dt className="text-ink/70">Inicio</dt>
        <dd>
          {timeMadrid(t.startedAt)}
          {t.startLat !== undefined && t.startLng !== undefined && (
            <> · <a className="text-brand underline" href={pointLink(t.startLat, t.startLng)} target="_blank" rel="noreferrer">ver punto de salida</a></>
          )}
          {t.startedSyncedAt && <span className="text-warn"> · sin conexión, recibido a las {timeMadrid(t.startedSyncedAt)}</span>}
        </dd>
        <dt className="text-ink/70">Llegada</dt>
        <dd>
          {t.arrivedAt ? timeMadrid(t.arrivedAt) : 'en camino'}
          {t.arrivedSyncedAt && <span className="text-warn"> · sin conexión, recibido a las {timeMadrid(t.arrivedSyncedAt)}</span>}
          {t.travelMinutes !== undefined && ` · ${hours(t.travelMinutes)} de desplazamiento`}
        </dd>
        <dt className="text-ink/70">Km por GPS</dt>
        <dd>
          {t.gpsPoints > 1 ? `${km} km (control; ${t.gpsPoints} puntos fiables${t.gpsRejected ? `, ${t.gpsRejected} descartados` : ''})` : 'Sin datos GPS (sin permiso o sin señal)'}
          {t.gpsGaps > 0 && (
            <span className="block text-sm font-medium text-warn">
              Hubo {t.gpsGaps} tramo(s) sin señal de más de 3 min (pantalla bloqueada o sin cobertura): los km GPS pueden quedarse cortos.
            </span>
          )}
          <span className="block text-sm text-muted">Se paga la distancia de la ruta; el GPS sirve para comprobarla.</span>
        </dd>
        {t.startLat !== undefined && t.startLng !== undefined && (
          <>
            <dt className="text-ink/70">Ruta</dt>
            <dd>
              <a className="text-brand underline" target="_blank" rel="noreferrer"
                href={directionsLink(address, { lat: t.startLat, lng: t.startLng, accuracy: 0 })}>
                Ver la ruta de la salida a la recogida en Google Maps
              </a>
            </dd>
          </>
        )}
      </dl>
    </Section>
  )
}
