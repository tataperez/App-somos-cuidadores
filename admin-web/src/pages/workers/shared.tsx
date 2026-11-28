import { zodResolver } from '@hookform/resolvers/zod'
import { useState, type ReactNode } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { ApiError } from '../../api/client'
import type { AbsenceInput } from '../../api/records'
import {
  ABSENCE_STATUS_LABEL, ABSENCE_TYPE_LABEL, DAY_LABEL, QUALIFICATION_LABEL,
  type Absence, type AbsenceType, type Qualification, type Slot,
} from '../../api/types'
import { formatDay, todayMadrid } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'

// ------------------------------------------------------------------ ausencias

const STATUS_STYLE: Record<Absence['status'], string> = {
  SOLICITADA: 'bg-amber-100 text-amber-900',
  APROBADA: 'bg-pine-soft text-pine',
  RECHAZADA: 'bg-alert-soft text-alert',
  CANCELADA: 'bg-ink/10 text-ink/70',
}

export function AbsenceList({ absences, actions, empty }: {
  absences: Absence[]
  actions?: (a: Absence) => ReactNode
  empty: string
}) {
  if (absences.length === 0) return <p className="text-ink/70">{empty}</p>
  return (
    <ul className="divide-y divide-ink/10" aria-label="Ausencias">
      {absences.map((a) => (
        <li key={a.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
          <div className="min-w-0">
            <p className="font-medium">
              {ABSENCE_TYPE_LABEL[a.type]}: {formatDay(a.startDate)}
              {a.endDate !== a.startDate && ` – ${formatDay(a.endDate)}`}
              <span className="font-normal text-ink/70"> ({a.days} {a.days === 1 ? 'día' : 'días'})</span>
            </p>
            {a.reason && <p className="text-sm text-ink/70">{a.reason}</p>}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <span className={`rounded px-2 py-0.5 text-sm ${STATUS_STYLE[a.status]}`}>{ABSENCE_STATUS_LABEL[a.status]}</span>
            {actions?.(a)}
          </div>
        </li>
      ))}
    </ul>
  )
}

const absenceSchema = z
  .object({
    type: z.enum(['VACACIONES', 'BAJA_MEDICA', 'ASUNTOS_PROPIOS', 'OTRA']),
    startDate: z.string().min(1, 'Indica la fecha de inicio'),
    endDate: z.string().min(1, 'Indica la fecha de fin'),
    reason: z.string().trim().max(500).optional(),
  })
  .refine((v) => !v.startDate || !v.endDate || v.endDate >= v.startDate, {
    path: ['endDate'], message: 'La fecha de fin no puede ser anterior a la de inicio',
  })
type AbsenceForm = z.infer<typeof absenceSchema>

export function AbsenceFormCard({ title, submitLabel, allowPast, onSubmit, onCancel }: {
  title: string
  submitLabel: string
  /** La oficina puede registrar bajas ya iniciadas; el trabajador solo solicitar a futuro. */
  allowPast: boolean
  onSubmit: (a: AbsenceInput) => Promise<void>
  onCancel: () => void
}) {
  const [error, setError] = useState<string | null>(null)
  const today = todayMadrid()
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<AbsenceForm>({
    resolver: zodResolver(absenceSchema),
    defaultValues: { type: 'VACACIONES' as AbsenceType, startDate: '', endDate: '', reason: '' },
  })
  const submit = async (v: AbsenceForm) => {
    setError(null)
    try {
      await onSubmit({ ...v, reason: v.reason || undefined })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar la ausencia.')
    }
  }
  return (
    <form onSubmit={handleSubmit(submit)} noValidate aria-label={title}
      className="mb-4 grid gap-4 rounded-md border border-pine/30 p-4 sm:grid-cols-2">
      <h3 className="font-medium sm:col-span-2">{title}</h3>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <SelectField label="Tipo" className="sm:col-span-2" {...register('type')}>
        {(Object.keys(ABSENCE_TYPE_LABEL) as AbsenceType[]).map((t) => (
          <option key={t} value={t}>{ABSENCE_TYPE_LABEL[t]}</option>
        ))}
      </SelectField>
      <TextField label="Desde" type="date" min={allowPast ? undefined : today} error={errors.startDate?.message}
        {...register('startDate')} />
      <TextField label="Hasta (incluido)" type="date" min={allowPast ? undefined : today}
        error={errors.endDate?.message} {...register('endDate')} />
      <TextField label="Motivo (opcional)" className="sm:col-span-2" error={errors.reason?.message}
        {...register('reason')} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>{submitLabel}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

// ------------------------------------------------------------------ habilitaciones y disponibilidad

export function QualificationList({ items, actions }: { items: Qualification[]; actions?: (q: Qualification) => ReactNode }) {
  if (items.length === 0) return <p className="text-ink/70">Sin habilitaciones registradas.</p>
  return (
    <ul className="divide-y divide-ink/10" aria-label="Habilitaciones">
      {items.map((q) => (
        <li key={q.id} className="flex flex-wrap items-center justify-between gap-3 py-3">
          <div className="min-w-0">
            <p className="font-medium">{q.type === 'OTRA' ? q.description : QUALIFICATION_LABEL[q.type]}</p>
            <p className="text-sm text-ink/70">
              {q.type !== 'OTRA' && q.description && `${q.description} · `}
              {q.issuedOn && `Obtenida: ${formatDay(q.issuedOn)} · `}
              {q.expiresOn ? `Caduca: ${formatDay(q.expiresOn)}` : 'Sin caducidad'}
            </p>
          </div>
          <div className="flex items-center gap-2">
            {q.expired && <span className="rounded bg-alert-soft px-2 py-0.5 text-sm text-alert">Caducada</span>}
            {q.expiresSoon && <span className="rounded bg-amber-100 px-2 py-0.5 text-sm text-amber-900">Caduca pronto</span>}
            {actions?.(q)}
          </div>
        </li>
      ))}
    </ul>
  )
}

export function AvailabilityView({ slots }: { slots: Slot[] }) {
  if (slots.length === 0) return <p className="text-ink/70">Sin disponibilidad registrada.</p>
  return (
    <dl className="grid grid-cols-[minmax(6rem,auto)_1fr] gap-x-4 gap-y-1">
      {[1, 2, 3, 4, 5, 6, 7].filter((d) => slots.some((s) => s.dayOfWeek === d)).map((d) => (
        <div key={d} className="contents">
          <dt className="text-ink/70">{DAY_LABEL[d]}</dt>
          <dd>{slots.filter((s) => s.dayOfWeek === d).map((s) => `${s.start.slice(0, 5)}–${s.end.slice(0, 5)}`).join(', ')}</dd>
        </div>
      ))}
    </dl>
  )
}

/** Editor de la semana: filas día + hora inicio + hora fin. El servidor valida los solapes. */
export function AvailabilityEditor({ initial, onSave, onCancel }: {
  initial: Slot[]
  onSave: (slots: Slot[]) => Promise<void>
  onCancel: () => void
}) {
  const [rows, setRows] = useState<Slot[]>(initial.map((s) => ({ ...s, start: s.start.slice(0, 5), end: s.end.slice(0, 5) })))
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const update = (i: number, patch: Partial<Slot>) => setRows((r) => r.map((row, j) => (j === i ? { ...row, ...patch } : row)))

  return (
    <div className="space-y-3" aria-label="Editar disponibilidad" role="group">
      {error && <Alert>{error}</Alert>}
      {rows.length === 0 && <p className="text-ink/70">Sin franjas. Añade una.</p>}
      {rows.map((row, i) => (
        <div key={i} className="flex flex-wrap items-end gap-2">
          <SelectField label="Día" className="w-36" value={row.dayOfWeek}
            onChange={(e) => update(i, { dayOfWeek: Number(e.target.value) })}>
            {[1, 2, 3, 4, 5, 6, 7].map((d) => <option key={d} value={d}>{DAY_LABEL[d]}</option>)}
          </SelectField>
          <TextField label="Desde" type="time" className="w-32" value={row.start}
            onChange={(e) => update(i, { start: e.target.value })} />
          <TextField label="Hasta" type="time" className="w-32" value={row.end}
            onChange={(e) => update(i, { end: e.target.value })} />
          <Button variant="secondary" aria-label={`Quitar franja ${i + 1}`}
            onClick={() => setRows((r) => r.filter((_, j) => j !== i))}>Quitar</Button>
        </div>
      ))}
      <div className="flex flex-wrap gap-3">
        <Button variant="secondary" onClick={() => setRows((r) => [...r, { dayOfWeek: 1, start: '09:00', end: '14:00' }])}>
          Añadir franja
        </Button>
        <Button disabled={busy} onClick={async () => {
          setBusy(true)
          setError(null)
          try {
            await onSave(rows)
          } catch (e) {
            setError(e instanceof ApiError ? e.message : 'No se pudo guardar la disponibilidad.')
          } finally {
            setBusy(false)
          }
        }}>Guardar disponibilidad</Button>
        <Button variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </div>
  )
}
