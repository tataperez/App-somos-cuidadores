import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import { servicesApi, serviceTypesApi } from '../../api/records'
import {
  SERVICE_PHASE_LABEL, SERVICE_STATUS_LABEL, type Page, type RecipientOption, type ServicePhase, type ServiceStatus,
  type ServiceSummary, type ServiceType,
} from '../../api/types'
import { addDays, dayLabelMadrid, groupByDay, Pagination, SearchBox, timeMadrid, todayMadrid, useLatest } from '../../components/common'
import { RecipientPicker } from '../../components/pickers'
import WeekCalendar, { mondayOf } from './WeekCalendar'
import { Alert, Button, SelectField, TextArea, TextField } from '../../components/ui'

export const STATUS_STYLE: Record<ServiceStatus, string> = {
  PENDIENTE: 'bg-amber-100 text-amber-900',
  OFERTADO: 'bg-sky-100 text-sky-900',
  ASIGNADO: 'bg-blue-100 text-blue-900',
  REALIZADO: 'bg-emerald-100 text-emerald-900',
  CANCELADO: 'bg-ink/10 text-ink/60 line-through',
}

export function ServiceStatusBadge({ status }: { status: ServiceStatus }) {
  return <span className={`rounded px-2 py-0.5 text-sm ${STATUS_STYLE[status]}`}>{SERVICE_STATUS_LABEL[status]}</span>
}

/** "1 h 52 min" a partir de minutos. */
export function minutesLabel(minutes?: number | null): string | null {
  if (minutes == null || minutes < 0) return null
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return h === 0 ? `${m} min` : m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** Horas reales de un servicio en la lista: recogida programada, inicio y fin reales y duración. */
function RealTimes({ s }: { s: ServiceSummary }) {
  if (!s.actualStart && !s.overdue) return null
  const d = minutesLabel(s.actualMinutes)
  return (
    <span className="mt-1 flex flex-wrap gap-x-3 gap-y-0.5 text-sm text-muted">
      <span>Recogida programada <span className="font-medium text-ink">{timeMadrid(s.start)}</span></span>
      <span>Inicio real <span className="font-medium text-ink">{s.actualStart ? timeMadrid(s.actualStart) : '—'}</span></span>
      <span>Fin real <span className="font-medium text-ink">{s.actualEnd ? timeMadrid(s.actualEnd) : '—'}</span></span>
      {d && <span>Duración <span className="font-medium text-ink">{d}</span></span>}
    </span>
  )
}

export default function ServicesPage() {
  const [params, setParams] = useSearchParams()
  const today = todayMadrid()
  const view = params.get('vista') === 'semana' ? 'semana' : 'lista'
  const monday = mondayOf(params.get('from') ?? today)
  const from = view === 'semana' ? monday : params.get('from') ?? today
  const to = view === 'semana' ? addDays(monday, 6) : params.get('to') ?? addDays(from, 13)
  const status = (params.get('status') ?? '') as ServiceStatus | ''
  const phase = (params.get('seguimiento') ?? '') as ServicePhase | ''
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<Page<ServiceSummary> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  const set = (patch: Record<string, string>) => {
    const next = new URLSearchParams(params)
    for (const [k, v] of Object.entries(patch)) {
      if (v) next.set(k, v)
      else next.delete(k)
    }
    setParams(next, { replace: true })
    setPage(0)
  }

  const latest = useLatest()
  const load = useCallback(async () => {
    const isLatest = latest()
    try {
      const filters = { from, to, status, phase, q }
      let result: Page<ServiceSummary>
      if (view === 'semana') {
        // La semana se ve entera: el servidor da 100 servicios como máximo por petición, así que se piden todas las páginas
        result = await servicesApi.search({ ...filters, page: 0, size: 100 })
        const rest = await Promise.all(Array.from({ length: Math.max(0, result.totalPages - 1) }, (_, i) =>
          servicesApi.search({ ...filters, page: i + 1, size: 100 })))
        result = { ...result, content: [...result.content, ...rest.flatMap((r) => r.content)] }
      } else {
        result = await servicesApi.search({ ...filters, page, size: 50 })
      }
      if (!isLatest()) return // llegó tarde: ya hay una búsqueda más reciente
      setData(result)
      setError(null)
    } catch (e) {
      if (!isLatest()) return
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los servicios.')
    }
  }, [from, to, status, phase, q, page, view, latest])

  useEffect(() => {
    void load()
  }, [load])

  const onSearch = useCallback((v: string) => {
    setQ(v)
    setPage(0)
  }, [])

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Servicios</h1>
        <div className="flex flex-wrap gap-2">
          <div role="group" aria-label="Vista" className="inline-flex overflow-hidden rounded-md border border-ink/20">
            {(['lista', 'semana'] as const).map((v) => (
              <button key={v} type="button" aria-pressed={view === v} onClick={() => set({ vista: v === 'semana' ? 'semana' : '' })}
                className={`min-h-11 px-4 ${view === v ? 'bg-brand text-white' : 'bg-white'}`}>
                {v === 'lista' ? 'Lista' : 'Semana'}
              </button>
            ))}
          </div>
          <Link to="/panel/servicios/conflictos" className="inline-flex min-h-11 items-center rounded-md border border-ink/20 bg-white px-4">
            Conflictos
          </Link>
          <Link to="/panel/servicios/recordatorios" className="inline-flex min-h-11 items-center rounded-md border border-ink/20 bg-white px-4">
            Recordatorios de traslados
          </Link>
          <Link to="/panel/tipos-servicio" className="inline-flex min-h-11 items-center rounded-md border border-ink/20 bg-white px-4">
            Tipos de servicio
          </Link>
          {!creating && <Button onClick={() => setCreating(true)}>Nuevo servicio</Button>}
        </div>
      </div>

      {creating && <NewServiceForm defaultDate={from > today ? from : today} onCancel={() => setCreating(false)} />}

      <div className="flex flex-wrap items-end gap-3">
        {view === 'lista' ? (
          <>
            <TextField label="Desde" type="date" className="w-40" value={from} onChange={(e) => set({ from: e.target.value })} />
            <TextField label="Hasta" type="date" className="w-40" value={to} onChange={(e) => set({ to: e.target.value })} />
          </>
        ) : (
          <div className="flex items-end gap-2">
            <Button variant="secondary" onClick={() => set({ from: addDays(monday, -7) })}>← Semana anterior</Button>
            <Button variant="secondary" onClick={() => set({ from: today })}>Hoy</Button>
            <Button variant="secondary" onClick={() => set({ from: addDays(monday, 7) })}>Semana siguiente →</Button>
          </div>
        )}
        <SelectField label="Estado" className="w-44" value={status} onChange={(e) => set({ status: e.target.value })}>
          <option value="">Todos</option>
          {(Object.keys(SERVICE_STATUS_LABEL) as ServiceStatus[]).map((s) => (
            <option key={s} value={s}>{SERVICE_STATUS_LABEL[s]}</option>
          ))}
        </SelectField>
        <SelectField label="Seguimiento" className="w-56" value={phase} onChange={(e) => set({ seguimiento: e.target.value })}>
          <option value="">Todos</option>
          {(Object.keys(SERVICE_PHASE_LABEL) as ServicePhase[]).map((p) => (
            <option key={p} value={p}>{SERVICE_PHASE_LABEL[p]}</option>
          ))}
        </SelectField>
        <SearchBox value={q} onChange={onSearch} placeholder="Persona, cliente o trabajador" />
      </div>

      {error && <Alert>{error}</Alert>}
      {!data && !error && <p>Cargando…</p>}
      {data && view === 'semana' && <WeekCalendar monday={monday} services={data.content} />}
      {data && view === 'lista' && data.content.length === 0 && (
        <p className="rounded-md border border-ink/10 bg-white p-4 text-ink/70">No hay servicios en estas fechas.</p>
      )}
      {data && view === 'lista' && groupByDay(data.content, (s) => s.start).map(([day, items]) => (
        <section key={day} aria-label={dayLabelMadrid(items[0].start)}>
          <h2 className="mb-2 font-medium text-ink/80">{dayLabelMadrid(items[0].start)}</h2>
          <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white">
            {items.map((s) => (
              <li key={s.id} className={s.overdue ? 'border-l-4 border-l-warn-line bg-warn-bg' : ''}>
                <Link to={`/panel/servicios/${s.id}`}
                  className="flex flex-wrap items-center justify-between gap-2 p-4 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand">
                  <span className="min-w-0">
                    <span className="block font-medium">
                      {s.endOpen ? `${timeMadrid(s.start)} · fin abierto` : `${timeMadrid(s.start)}–${timeMadrid(s.end)}`} · {s.recipientName}
                    </span>
                    <span className="block text-sm text-ink/70">{s.typeName} · {s.address}</span>
                    <RealTimes s={s} />
                  </span>
                  <span className="flex flex-wrap items-center gap-2 text-sm">
                    {s.workerName && <span>{s.workerName}</span>}
                    {s.status === 'OFERTADO' && <span className="text-ink/60">{s.openProposals} propuesta(s)</span>}
                    {s.overdue && (
                      <span className="inline-flex items-center gap-1.5 rounded-full bg-warn-soft px-2.5 py-0.5 text-xs font-semibold text-warn">
                        <span aria-hidden="true" className="h-2 w-2 rounded-full bg-warn-line" />
                        {s.actualStart ? 'Sin finalizar' : 'Sin iniciar'} · {s.endOpen ? 'supera lo estimado' : 'fuera de hora'}
                      </span>
                    )}
                    {s.status === 'ASIGNADO' && s.actualStart && !s.overdue && (
                      <span className="rounded-full bg-brand-soft px-2.5 py-0.5 text-xs font-semibold text-brand">En curso</span>
                    )}
                    {s.endedOffline && (
                      <span className="rounded-full bg-paper px-2.5 py-0.5 text-xs font-medium text-muted" title="Finalizado sin conexión: la hora es la del móvil">
                        Sin conexión
                      </span>
                    )}
                    <ServiceStatusBadge status={s.status} />
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      ))}
      {data && view === 'lista' && <Pagination page={data.page} totalPages={data.totalPages} onPage={setPage} />}
    </div>
  )
}

export function useServiceTypes() {
  const [types, setTypes] = useState<ServiceType[]>([])
  useEffect(() => {
    serviceTypesApi.list().then(setTypes).catch(() => setTypes([]))
  }, [])
  return types
}

function NewServiceForm({ defaultDate, onCancel }: { defaultDate: string; onCancel: () => void }) {
  const navigate = useNavigate()
  const types = useServiceTypes()
  const [recipient, setRecipient] = useState<RecipientOption | null>(null)
  const [typeId, setTypeId] = useState('')
  const [date, setDate] = useState(defaultDate)
  const [startTime, setStartTime] = useState('09:00')
  // Nunca se sabe cuándo terminará: la hora de fin la marca la trabajadora al pulsar «Finalizar servicio»
  const [estimate, setEstimate] = useState('120')
  const [instructions, setInstructions] = useState('')
  const [destination, setDestination] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const isTransfer = types.find((t) => t.id === (typeId || types[0]?.id))?.category === 'TRASLADO'

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    const errs: Record<string, string> = {}
    if (!recipient) errs.recipient = 'Elige la persona atendida'
    if (!(typeId || types[0]?.id)) errs.type = 'Elige el tipo de servicio'
    if (!date) errs.date = 'Indica el día'
    setErrors(errs)
    if (Object.keys(errs).length) return
    setBusy(true)
    setError(null)
    try {
      const s = await servicesApi.create({
        careRecipientId: recipient!.id, serviceTypeId: typeId || types[0].id, date, startTime,
        estimatedMinutes: Number(estimate), instructions: instructions || undefined,
        destination: isTransfer ? destination.trim() || undefined : undefined,
      })
      navigate(`/panel/servicios/${s.id}`, { state: { created: true } })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo crear el servicio.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} noValidate aria-label="Nuevo servicio"
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-5 sm:grid-cols-2">
      <h2 className="text-lg font-medium sm:col-span-2">Nuevo servicio</h2>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <div className="sm:col-span-2">
        <RecipientPicker value={recipient} onChange={setRecipient} error={errors.recipient} />
      </div>
      <SelectField label="Tipo de servicio" className="sm:col-span-2" value={typeId || types[0]?.id || ''}
        error={errors.type} onChange={(e) => setTypeId(e.target.value)}>
        {types.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
      </SelectField>
      <TextField label="Día" type="date" min={todayMadrid()} value={date} error={errors.date}
        onChange={(e) => setDate(e.target.value)} />
      <div className="grid grid-cols-2 gap-3">
        <TextField label="Hora de recogida" type="time" value={startTime}
          onChange={(e) => setStartTime(e.target.value)} />
        <SelectField label="Duración estimada" value={estimate} onChange={(e) => setEstimate(e.target.value)}>
          {[60, 90, 120, 180, 240, 300, 360, 480, 600, 720].map((m) => (
            <option key={m} value={m}>{m % 60 === 0 ? `${m / 60} h` : `${Math.floor(m / 60)} h ${m % 60} min`}</option>
          ))}
        </SelectField>
      </div>
      <p className="text-sm text-muted sm:col-span-2">
        Fin abierto: la hora de fin la marca la trabajadora al pulsar «Finalizar servicio». La duración estimada solo
        sirve para planificar su agenda; se paga y se cobra el tiempo real.
      </p>
      {isTransfer && (
        <TextField label="Destino del traslado" className="sm:col-span-2" value={destination} maxLength={420}
          hint="A dónde hay que llevar a la persona (hospital, centro de salud…). La recogida es su dirección."
          onChange={(e) => setDestination(e.target.value)} />
      )}
      <TextArea label="Instrucciones para el trabajador" className="sm:col-span-2" value={instructions}
        onChange={(e) => setInstructions(e.target.value)} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Crear servicio'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
