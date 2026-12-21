import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { ApiError } from '../../api/client'
import { carePeriodsApi, workersApi } from '../../api/records'
import type { CarePeriodStatus, CarePeriodSummary, RecipientOption } from '../../api/types'
import { addDays, formatDay, todayMadrid } from '../../components/common'
import { RecipientPicker, WorkerPicker } from '../../components/pickers'
import { Alert, Button, TextArea, TextField } from '../../components/ui'

/** Etiqueta del estado del periodo, con lo que hay que decidir. */
export function periodState(p: CarePeriodSummary): { label: string; tone: string } {
  if (p.status === 'FINALIZADO') return { label: `Finalizado el ${formatDay(p.actualEndDate)}`, tone: 'bg-ink/5 text-ink/70' }
  if (p.pastExpectedEnd) return { label: 'Fin previsto superado: decidir', tone: 'bg-alert/10 text-alert' }
  if (p.endsTomorrow) return { label: 'Termina mañana: decidir', tone: 'bg-amber-100 text-amber-900' }
  return { label: 'Activo', tone: 'bg-ok/10 text-ok' }
}

/**
 * Asistencia hospitalaria por periodos: paciente, trabajador, inicio, fin previsto y turno. Cada día es un servicio
 * normal (horas, facturación y liquidación). La víspera del fin previsto la oficina recibe un aviso para decidir.
 */
export default function CarePeriodsPage() {
  const [status, setStatus] = useState<CarePeriodStatus | ''>('ACTIVO')
  const [items, setItems] = useState<CarePeriodSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  useEffect(() => {
    setItems(null)
    carePeriodsApi.list(status || undefined).then(setItems)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los periodos.'))
  }, [status])

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Asistencia hospitalaria</h1>
        {!creating && <Button onClick={() => setCreating(true)}>Nuevo periodo</Button>}
      </div>
      <p className="text-ink/70">
        Cada día del periodo es un servicio asignado al trabajador, con sus horas reales. La víspera del fin previsto
        recibirás un aviso para confirmar el fin, prorrogar, cambiar la fecha, retirar al trabajador o mantenerlo.
        Nada se finaliza solo.
      </p>
      {creating && <NewPeriodForm onCancel={() => setCreating(false)} />}
      <div className="flex gap-2" role="group" aria-label="Filtrar por estado">
        {([['ACTIVO', 'Activos'], ['FINALIZADO', 'Finalizados'], ['', 'Todos']] as const).map(([v, label]) => (
          <button key={label} type="button" onClick={() => setStatus(v)} aria-pressed={status === v}
            className={`min-h-11 rounded-md border px-4 ${status === v ? 'border-brand bg-brand text-white' : 'border-ink/20 bg-white'}`}>
            {label}
          </button>
        ))}
      </div>
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && <p className="rounded-md border border-ink/10 bg-white p-4 text-ink/70">No hay periodos.</p>}
      {items && items.length > 0 && (
        <ul className="space-y-3" aria-label="Periodos de asistencia">
          {items.map((p) => {
            const st = periodState(p)
            return (
              <li key={p.id} className="rounded-md border border-ink/10 bg-white p-4">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <Link to={`/panel/hospitalaria/${p.id}`} className="font-medium text-brand underline">
                    {p.recipientName} · {p.place}
                  </Link>
                  <span className={`rounded-full px-2.5 py-0.5 text-sm font-medium ${st.tone}`}>{st.label}</span>
                </div>
                <p className="mt-1 text-sm">
                  Del {formatDay(p.startDate)} al {formatDay(p.expectedEndDate)} (fin previsto) · turno {p.shiftStart.slice(0, 5)}–{p.shiftEnd.slice(0, 5)}
                  {p.extensions > 0 && ` · ${p.extensions === 1 ? '1 prórroga' : `${p.extensions} prórrogas`}`}
                </p>
                <p className="text-sm text-ink/70">{p.clientName} · {p.workerName ?? <span className="text-alert">sin trabajador</span>}</p>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}

function NewPeriodForm({ onCancel }: { onCancel: () => void }) {
  const navigate = useNavigate()
  const [recipient, setRecipient] = useState<RecipientOption | null>(null)
  const [worker, setWorker] = useState<{ id: string; name: string } | null>(null)
  const [picking, setPicking] = useState(false)
  const [startDate, setStartDate] = useState(addDays(todayMadrid(), 1))
  const [endDate, setEndDate] = useState(addDays(todayMadrid(), 7))
  const [shiftStart, setShiftStart] = useState('08:00')
  const [shiftEnd, setShiftEnd] = useState('20:00')
  const [place, setPlace] = useState('')
  const [notes, setNotes] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const pickWorker = async (ids: string[]) => {
    setPicking(false)
    const w = await workersApi.get(ids[0]).catch(() => null)
    if (w) setWorker({ id: w.id, name: w.fullName })
  }

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    const errs: Record<string, string> = {}
    if (!recipient) errs.recipient = 'Elige el paciente'
    if (!startDate) errs.start = 'Indica el día de inicio'
    else if (startDate < todayMadrid()) errs.start = 'No puede empezar en un día pasado'
    if (!endDate) errs.end = 'Indica el fin previsto'
    else if (startDate && endDate < startDate) errs.end = 'No puede ser anterior al inicio'
    if (!shiftStart || !shiftEnd) errs.shift = 'Indica el turno'
    else if (shiftStart === shiftEnd) errs.shift = 'El turno debe empezar y terminar a horas distintas'
    setErrors(errs)
    if (Object.keys(errs).length) return
    setBusy(true)
    setError(null)
    try {
      const d = await carePeriodsApi.create({
        careRecipientId: recipient!.id, workerId: worker?.id, startDate, expectedEndDate: endDate, shiftStart, shiftEnd,
        place: place.trim() || undefined, notes: notes.trim() || undefined,
      })
      navigate(`/panel/hospitalaria/${d.period.id}`, { state: { created: true } })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo crear el periodo.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} noValidate aria-label="Nuevo periodo"
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-5 sm:grid-cols-2">
      <h2 className="text-lg font-medium sm:col-span-2">Nuevo periodo de asistencia hospitalaria</h2>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <div className="sm:col-span-2">
        <RecipientPicker value={recipient} onChange={setRecipient} error={errors.recipient} />
      </div>
      <TextField label="Inicio" type="date" min={todayMadrid()} value={startDate} error={errors.start}
        onChange={(e) => setStartDate(e.target.value)} />
      <TextField label="Fin previsto" type="date" min={startDate} value={endDate} error={errors.end}
        hint="Se podrá prorrogar o adelantar" onChange={(e) => setEndDate(e.target.value)} />
      <div className="grid grid-cols-2 gap-3 sm:col-span-2">
        <TextField label="Turno: desde" type="time" value={shiftStart} error={errors.shift}
          onChange={(e) => setShiftStart(e.target.value)} />
        <TextField label="Turno: hasta" type="time" value={shiftEnd} hint="Si es menor, termina al día siguiente"
          onChange={(e) => setShiftEnd(e.target.value)} />
      </div>
      <TextField label="Lugar" className="sm:col-span-2" value={place} maxLength={420}
        hint="Hospital, planta y habitación. Si lo dejas vacío, se usa la dirección del paciente."
        onChange={(e) => setPlace(e.target.value)} />
      <TextArea label="Notas para el trabajador" className="sm:col-span-2" value={notes} maxLength={2000}
        onChange={(e) => setNotes(e.target.value)} />
      <div className="space-y-2 sm:col-span-2">
        <p className="text-sm font-medium">Trabajador (opcional)</p>
        {worker && !picking && (
          <p className="flex flex-wrap items-center gap-3">
            <span>{worker.name}</span>
            <button type="button" className="text-sm text-brand underline" onClick={() => setWorker(null)}>Quitar</button>
          </p>
        )}
        {!worker && !picking && (
          <Button type="button" variant="secondary" onClick={() => setPicking(true)}>Elegir trabajador</Button>
        )}
        {picking && <WorkerPicker mode="single" submitLabel="Elegir" onSubmit={(ids) => void pickWorker(ids)}
          onCancel={() => setPicking(false)} />}
        {!worker && !picking && <p className="text-sm text-muted">Sin trabajador, los días quedan pendientes de asignar.</p>}
      </div>
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>{busy ? 'Guardando…' : 'Crear periodo'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
