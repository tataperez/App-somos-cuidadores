import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { carePeriodsApi } from '../../api/records'
import { SERVICE_STATUS_LABEL, type CarePeriodDetail } from '../../api/types'
import { addDays, formatDay, Section, todayMadrid } from '../../components/common'
import { WorkerPicker } from '../../components/pickers'
import { Alert, Button, TextField } from '../../components/ui'
import { periodState } from './CarePeriodsPage'

type Action = 'extend' | 'change' | 'finish' | 'keep' | 'remove' | 'worker'

const WHEN = new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })

/** Ficha del periodo: sus días, su historial y las decisiones de la oficina (nada ocurre solo). */
export default function CarePeriodDetailPage() {
  const { id = '' } = useParams()
  const location = useLocation()
  const [d, setD] = useState<CarePeriodDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(
    (location.state as { created?: boolean } | null)?.created ? 'Periodo creado: los días ya están en la agenda.' : null)
  const [action, setAction] = useState<Action | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    carePeriodsApi.get(id).then(setD)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudo cargar el periodo.'))
  }, [id])
  useEffect(load, [load])

  const run = async (call: (version: number) => Promise<CarePeriodDetail>, done: string) => {
    if (!d || busy) return
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      setD(await call(d.version))
      setAction(null)
      setMessage(done)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar. Inténtalo de nuevo.')
      if (e instanceof ApiError && e.status === 409 && !e.message.includes('no puede hacer')) load()
    } finally {
      setBusy(false)
    }
  }

  if (!d) {
    return (
      <div className="space-y-4">
        <Link to="/panel/hospitalaria" className="text-sm text-brand underline">← Volver a asistencia hospitalaria</Link>
        {error ? <Alert>{error}</Alert> : <p>Cargando…</p>}
      </div>
    )
  }
  const p = d.period
  const st = periodState(p)
  const active = p.status === 'ACTIVO'
  return (
    <div className="space-y-5">
      <Link to="/panel/hospitalaria" className="text-sm text-brand underline">← Volver a asistencia hospitalaria</Link>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <h1 className="text-2xl font-semibold">{p.recipientName}</h1>
        <span className={`rounded-full px-3 py-1 text-sm font-medium ${st.tone}`}>{st.label}</span>
      </div>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {active && (p.endsTomorrow || p.pastExpectedEnd) && (
        <div className="rounded-md border border-amber-300 bg-amber-50 p-4 text-amber-950" role="status">
          {p.endsTomorrow ? 'Mañana' : `El ${formatDay(p.expectedEndDate)}`} finaliza el periodo previsto de asistencia
          hospitalaria{p.workerName ? ` de ${p.workerName}` : ''}. Verifica si el paciente continúa hospitalizado o si
          recibió el alta, y gestiona la finalización o la continuidad.
        </div>
      )}
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 rounded-md border border-ink/10 bg-white p-4 text-sm">
        <dt className="text-ink/70">Cliente</dt><dd><Link className="text-brand underline" to={`/panel/clientes/${d.clientId}`}>{p.clientName}</Link></dd>
        <dt className="text-ink/70">Lugar</dt><dd>{p.place}</dd>
        <dt className="text-ink/70">Trabajador</dt><dd>{p.workerName ?? <span className="text-alert">Sin trabajador asignado</span>}</dd>
        <dt className="text-ink/70">Inicio</dt><dd>{formatDay(p.startDate)}</dd>
        <dt className="text-ink/70">Fin previsto</dt><dd>{formatDay(p.expectedEndDate)}{p.extensions > 0 && ` (${p.extensions === 1 ? '1 prórroga' : `${p.extensions} prórrogas`})`}</dd>
        {p.actualEndDate && (<><dt className="text-ink/70">Último día</dt><dd>{formatDay(p.actualEndDate)}</dd></>)}
        <dt className="text-ink/70">Turno</dt><dd>{p.shiftStart.slice(0, 5)}–{p.shiftEnd.slice(0, 5)}{p.shiftEnd < p.shiftStart && ' (termina al día siguiente)'}</dd>
        <dt className="text-ink/70">Tipo</dt><dd>{d.typeName}</dd>
        {d.notes && (<><dt className="text-ink/70">Notas</dt><dd className="whitespace-pre-line">{d.notes}</dd></>)}
      </dl>

      {active && (
        <Section title="Decisiones">
          <div className="flex flex-wrap gap-2" role="group" aria-label="Decisiones del periodo">
            <Button variant={action === 'finish' ? 'primary' : 'secondary'} onClick={() => setAction('finish')}>Confirmar finalización</Button>
            <Button variant={action === 'extend' ? 'primary' : 'secondary'} onClick={() => setAction('extend')}>Prorrogar</Button>
            <Button variant={action === 'change' ? 'primary' : 'secondary'} onClick={() => setAction('change')}>Cambiar fecha de fin</Button>
            <Button variant={action === 'keep' ? 'primary' : 'secondary'} onClick={() => setAction('keep')}>Mantener activo</Button>
            <Button variant={action === 'worker' ? 'primary' : 'secondary'} onClick={() => setAction('worker')}>
              {p.workerName ? 'Cambiar trabajador' : 'Asignar trabajador'}
            </Button>
            {p.workerName && (
              <Button variant={action === 'remove' ? 'primary' : 'secondary'} onClick={() => setAction('remove')}>Retirar trabajador</Button>
            )}
          </div>
          <div className="mt-4">
            {action === 'extend' && (
              <DateForm label="Prorrogar hasta" submit="Prorrogar" busy={busy} min={addDays(p.expectedEndDate, 1)}
                initial={addDays(p.expectedEndDate, 7)} hint="Se añaden los días, asignados al mismo trabajador."
                onCancel={() => setAction(null)}
                onSubmit={(date, note) => void run((v) => carePeriodsApi.changeEnd(id, v, date, note), `Prorrogado hasta el ${formatDay(date)}.`)} />
            )}
            {action === 'change' && (
              <DateForm label="Nueva fecha de fin prevista" submit="Cambiar fecha" busy={busy} min={addDays(todayMadrid(), -1)}
                initial={p.expectedEndDate} hint="Si es anterior, los días posteriores se cancelan (los ya empezados no)."
                onCancel={() => setAction(null)}
                onSubmit={(date, note) => void run((v) => carePeriodsApi.changeEnd(id, v, date, note), `Nueva fecha de fin: ${formatDay(date)}.`)} />
            )}
            {action === 'finish' && (
              <DateForm label="Último día de asistencia" submit="Confirmar finalización" busy={busy} min={addDays(p.startDate, -1)}
                max={p.expectedEndDate} initial={todayMadrid() < p.expectedEndDate ? todayMadrid() : p.expectedEndDate}
                hint="Los días posteriores se cancelan. Queda en el historial." onCancel={() => setAction(null)}
                onSubmit={(date, note) => void run((v) => carePeriodsApi.finish(id, v, date, note), 'Periodo finalizado.')} />
            )}
            {action === 'keep' && (
              <NoteForm submit="Mantener activo" busy={busy} hint="El periodo sigue igual; queda anotado y se retira el aviso de fin previsto."
                onCancel={() => setAction(null)}
                onSubmit={(note) => void run((v) => carePeriodsApi.keep(id, v, note), 'Anotado: el periodo se mantiene activo.')} />
            )}
            {action === 'remove' && (
              <NoteForm submit="Retirar trabajador" busy={busy} hint="Los días que aún no han empezado quedan pendientes de asignar. Se le avisará."
                onCancel={() => setAction(null)}
                onSubmit={(note) => void run((v) => carePeriodsApi.removeWorker(id, v, note), 'Trabajador retirado del periodo.')} />
            )}
            {action === 'worker' && (
              <WorkerPicker mode="single" submitLabel={p.workerName ? 'Cambiar trabajador' : 'Asignar'} busy={busy}
                onCancel={() => setAction(null)}
                onSubmit={(ids) => void run((v) => carePeriodsApi.assignWorker(id, v, ids[0]), 'Trabajador asignado a los días que quedan.')} />
            )}
          </div>
        </Section>
      )}

      <Section title={`Días (${d.days.length})`}>
        <ul className="divide-y divide-ink/10 text-sm" aria-label="Días del periodo">
          {d.days.map((day) => (
            <li key={day.serviceId} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <Link className="text-brand underline" to={`/panel/servicios/${day.serviceId}`}>{formatDay(day.day)}</Link>
              <span className="text-ink/70">
                {day.workerName ?? 'sin trabajador'} · {SERVICE_STATUS_LABEL[day.status] ?? day.status}
                {day.actualMinutes != null && ` · ${Math.round(day.actualMinutes / 6) / 10} h reales`}
              </span>
            </li>
          ))}
        </ul>
      </Section>

      <Section title="Historial">
        <ol className="space-y-2 text-sm" aria-label="Historial del periodo">
          {d.events.map((e, i) => (
            <li key={i} className="rounded-md bg-paper p-2">
              <span className="font-medium">{e.label}</span>
              {e.kind === 'PRORROGA' || e.kind === 'CAMBIO_FIN'
                ? ` · del ${formatDay(e.previousEnd)} al ${formatDay(e.newEnd)}`
                : e.kind === 'FINALIZADO' ? ` · último día ${formatDay(e.newEnd)}`
                  : e.kind === 'ALTA' ? ` · fin previsto ${formatDay(e.newEnd)}` : ''}
              {e.workerName && ` · ${e.workerName}`}
              {e.note && <span className="block">«{e.note}»</span>}
              <span className="block text-ink/60">{WHEN.format(new Date(e.at))}{e.actorName && ` · ${e.actorName}`}</span>
            </li>
          ))}
        </ol>
      </Section>
    </div>
  )
}

function DateForm({ label, submit, busy, min, max, initial, hint, onSubmit, onCancel }: {
  label: string
  submit: string
  busy: boolean
  min?: string
  max?: string
  initial: string
  hint: string
  onSubmit: (date: string, note?: string) => void
  onCancel: () => void
}) {
  const [date, setDate] = useState(initial)
  const [note, setNote] = useState('')
  const [error, setError] = useState<string>()
  const send = (e: FormEvent) => {
    e.preventDefault()
    if (!date) return setError('Indica la fecha')
    if (min && date < min) return setError(`No puede ser anterior al ${formatDay(min)}`)
    if (max && date > max) return setError(`No puede ser posterior al ${formatDay(max)}`)
    setError(undefined)
    onSubmit(date, note.trim() || undefined)
  }
  return (
    <form onSubmit={send} noValidate aria-label={submit} className="grid gap-3 rounded-md border border-brand/30 p-4 sm:grid-cols-2">
      <TextField label={label} type="date" min={min} max={max} value={date} error={error} hint={hint}
        onChange={(e) => setDate(e.target.value)} />
      <TextField label="Nota (opcional)" value={note} maxLength={500} onChange={(e) => setNote(e.target.value)} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>{submit}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function NoteForm({ submit, busy, hint, onSubmit, onCancel }: {
  submit: string
  busy: boolean
  hint: string
  onSubmit: (note?: string) => void
  onCancel: () => void
}) {
  const [note, setNote] = useState('')
  return (
    <form onSubmit={(e) => { e.preventDefault(); onSubmit(note.trim() || undefined) }} aria-label={submit}
      className="grid gap-3 rounded-md border border-brand/30 p-4">
      <TextField label="Nota (opcional)" value={note} maxLength={500} hint={hint} onChange={(e) => setNote(e.target.value)} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={busy}>{submit}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
