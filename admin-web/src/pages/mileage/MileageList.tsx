import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { mileageApi } from '../../api/records'
import { MILEAGE_KIND_LABEL, MILEAGE_STATUS_LABEL, type MileageRecord, type MileageStatus } from '../../api/types'
import { useAuth } from '../../auth/AuthProvider'
import { dayLabelMadrid, timeMadrid } from '../../components/common'
import { Alert, Button, TextField } from '../../components/ui'

const STATUS_STYLE: Record<MileageStatus, string> = {
  PENDIENTE: 'bg-amber-100 text-amber-900',
  CALCULADO: 'bg-sky-100 text-sky-900',
  AUTORIZADO: 'bg-emerald-100 text-emerald-900',
}

export function km(v: number | undefined | null): string {
  return v === undefined || v === null ? '—' : `${new Intl.NumberFormat('es-ES', { maximumFractionDigits: 2 }).format(v)} km`
}

/**
 * Lista de registros de km con sus acciones. Fijar km y marcar si se cobran requiere KILOMETROS_AUTORIZAR
 * (administración); recalcular con el proveedor de mapas está al alcance de quien gestiona servicios.
 */
export default function MileageList({ records, showService = false, onChanged }: {
  records: MileageRecord[]
  showService?: boolean
  onChanged: (updated: MileageRecord) => void
}) {
  if (records.length === 0) return <p className="text-ink/70">No hay km registrados.</p>
  return (
    <ul className="divide-y divide-ink/10" aria-label="Kilómetros">
      {records.map((r) => <MileageRow key={r.id} record={r} showService={showService} onChanged={onChanged} />)}
    </ul>
  )
}

function MileageRow({ record: r, showService, onChanged }: {
  record: MileageRecord
  showService: boolean
  onChanged: (updated: MileageRecord) => void
}) {
  const { can } = useAuth()
  const canAuthorize = can('KILOMETROS_AUTORIZAR')
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const run = async (fn: () => Promise<MileageRecord>) => {
    setBusy(true)
    setError(null)
    try {
      onChanged(await fn())
      setEditing(false)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <li className="space-y-2 py-3" aria-label={MILEAGE_KIND_LABEL[r.kind]}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-0">
          <p className="font-medium">{MILEAGE_KIND_LABEL[r.kind]}</p>
          {showService && (
            <p className="text-sm">
              <Link className="text-brand underline" to={`/panel/servicios/${r.serviceId}`}>
                {dayLabelMadrid(r.serviceStart)}, {timeMadrid(r.serviceStart)} · {r.typeName} · {r.recipientName}
              </Link>
              {' · '}{r.workerName}
            </p>
          )}
          {r.kind === 'DESPLAZAMIENTO' && (
            <p className="text-sm text-ink/70">{r.originAddress} → {r.destinationAddress}</p>
          )}
        </div>
        <span className={`rounded px-2 py-0.5 text-sm ${STATUS_STYLE[r.status]}`}>{MILEAGE_STATUS_LABEL[r.status]}</span>
      </div>

      <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-sm sm:grid-cols-4">
        {r.kind === 'DESPLAZAMIENTO' && (
          <div><dt className="text-ink/60">Por mapas</dt>
            <dd>{km(r.kmCalculated)}{r.travelMinutes !== undefined && ` · ${r.travelMinutes} min`}</dd></div>
        )}
        {r.kind === 'SERVICIO' && <div><dt className="text-ink/60">Declarados</dt><dd>{km(r.kmDeclared)}</dd></div>}
        <div><dt className="text-ink/60">Autorizados</dt><dd>{km(r.kmAuthorized)}</dd></div>
        <div><dt className="text-ink/60">Cuentan</dt><dd className="font-medium">{km(r.effectiveKm)}</dd></div>
        <div><dt className="text-ink/60">Al cliente</dt><dd>{r.billableToClient ? 'Se cobran' : 'No se cobran'}</dd></div>
      </dl>
      {r.calculationError && r.status === 'PENDIENTE' && <p className="text-sm text-amber-900">{r.calculationError}</p>}
      {r.authorizationReason && <p className="text-sm text-ink/70">Motivo: {r.authorizationReason}</p>}
      {error && <Alert>{error}</Alert>}

      {editing ? (
        <AuthorizeForm record={r} busy={busy} onCancel={() => setEditing(false)}
          onSave={(value, reason) => run(() => mileageApi.authorize(r.id, r.version, value, reason))} />
      ) : (
        <div className="flex flex-wrap gap-2">
          {canAuthorize && (
            <Button variant={r.status === 'PENDIENTE' ? 'primary' : 'secondary'} onClick={() => setEditing(true)}>
              {r.kmAuthorized !== undefined ? 'Cambiar km autorizados' : r.status === 'PENDIENTE' ? 'Introducir km' : 'Corregir km'}
            </Button>
          )}
          {r.kind === 'DESPLAZAMIENTO' && r.kmCalculated === undefined && (
            <Button variant="secondary" disabled={busy} onClick={() => void run(() => mileageApi.recalculate(r.id))}>
              Volver a calcular
            </Button>
          )}
          {canAuthorize && (
            <Button variant="secondary" disabled={busy}
              onClick={() => void run(() => mileageApi.billable(r.id, r.version, !r.billableToClient))}>
              {r.billableToClient ? 'No cobrar al cliente' : 'Cobrar al cliente'}
            </Button>
          )}
        </div>
      )}
    </li>
  )
}

function AuthorizeForm({ record, busy, onSave, onCancel }: {
  record: MileageRecord
  busy: boolean
  onSave: (km: number, reason: string) => void
  onCancel: () => void
}) {
  const initial = record.kmAuthorized ?? record.kmDeclared ?? record.kmCalculated
  const [value, setValue] = useState(initial === undefined ? '' : String(initial))
  const [reason, setReason] = useState('')
  const [errors, setErrors] = useState<{ km?: string; reason?: string }>({})
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const n = Number(value.replace(',', '.'))
    const next: typeof errors = {}
    if (value.trim() === '' || Number.isNaN(n) || n < 0 || n > 2000) next.km = 'Indica los km (entre 0 y 2000)'
    if (!reason.trim()) next.reason = 'Indica el motivo'
    setErrors(next)
    if (!next.km && !next.reason) onSave(n, reason.trim())
  }
  return (
    <form onSubmit={submit} aria-label="Autorizar km" className="grid gap-3 rounded-md border border-ink/10 p-3 sm:grid-cols-[10rem_1fr]">
      <TextField label="Km" inputMode="decimal" value={value} error={errors.km} onChange={(e) => setValue(e.target.value)} />
      <TextField label="Motivo" value={reason} error={errors.reason}
        hint={record.status === 'PENDIENTE' ? 'p. ej. «Según el cuentakilómetros»' : undefined}
        onChange={(e) => setReason(e.target.value)} />
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar km</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
