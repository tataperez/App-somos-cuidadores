import { zodResolver } from '@hookform/resolvers/zod'
import { useCallback, useEffect, useState } from 'react'
import { useForm, type FieldErrors, type UseFormRegister } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { ApiError } from '../../api/client'
import { workersApi } from '../../api/records'
import type { Page, RecordStatus, WorkerSummary } from '../../api/types'
import { applyServerError, clean, Pagination, SearchBox, StatusBadge, useLatest } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'
import { workerSchema, type WorkerForm } from '../clients/schemas'

export default function WorkersPage() {
  const [q, setQ] = useState('')
  const [status, setStatus] = useState<RecordStatus | ''>('ACTIVO')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<Page<WorkerSummary> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  const latest = useLatest()
  const load = useCallback(async () => {
    const isLatest = latest()
    try {
      const result = await workersApi.search({ q, status, page })
      if (!isLatest()) return // llegó tarde: ya hay una búsqueda más reciente
      setData(result)
      setError(null)
    } catch (e) {
      if (!isLatest()) return
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los trabajadores.')
    }
  }, [q, status, page, latest])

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
        <h1 className="text-2xl font-semibold">Trabajadores</h1>
        {!creating && <Button onClick={() => setCreating(true)}>Nuevo trabajador</Button>}
      </div>
      {creating && <NewWorkerForm onCancel={() => setCreating(false)} />}

      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={q} onChange={onSearch} placeholder="Nombre, identificación, teléfono o correo" />
        <SelectField label="Estado" className="w-40" value={status}
          onChange={(e) => { setStatus(e.target.value as RecordStatus | ''); setPage(0) }}>
          <option value="ACTIVO">De alta</option>
          <option value="INACTIVO">De baja</option>
          <option value="">Todos</option>
        </SelectField>
      </div>

      {error && <Alert>{error}</Alert>}
      {!data && !error && <p>Cargando…</p>}
      {data && data.content.length === 0 && (
        <p className="rounded-md border border-ink/10 bg-white p-4 text-ink/70">
          {q ? 'No hay trabajadores que coincidan con la búsqueda.' : 'Todavía no hay trabajadores. Crea el primero.'}
        </p>
      )}
      {data && data.content.length > 0 && (
        <ul aria-label="Lista de trabajadores" className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white">
          {data.content.map((w) => (
            <li key={w.id}>
              <Link to={`/panel/trabajadores/${w.id}`}
                className="flex flex-wrap items-center justify-between gap-2 p-4 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand">
                <span className="min-w-0">
                  <span className="block font-medium">{w.fullName}</span>
                  <span className="block text-sm text-ink/70">{[w.taxId, w.phone, w.email].filter(Boolean).join(' · ')}</span>
                </span>
                <span className="flex flex-wrap items-center gap-2 text-sm">
                  {w.pendingAbsences > 0 && (
                    <span className="rounded bg-amber-100 px-2 py-0.5 text-amber-900">
                      {w.pendingAbsences} ausencia{w.pendingAbsences > 1 ? 's' : ''} pendiente{w.pendingAbsences > 1 ? 's' : ''}
                    </span>
                  )}
                  {w.expiredQualifications > 0 && (
                    <span className="rounded bg-alert-soft px-2 py-0.5 text-alert">Habilitación caducada</span>
                  )}
                  {!w.hasAccess && <span className="text-ink/60">Sin acceso a la app</span>}
                  <StatusBadge status={w.status} />
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
      {data && <Pagination page={data.page} totalPages={data.totalPages} onPage={setPage} />}
    </div>
  )
}

export const WORKER_ERRORS = {
  'nif-invalido': 'taxId', 'nif-duplicado': 'taxId', 'email-invalido': 'email', 'telefono-invalido': 'phone',
} as const

function NewWorkerForm({ onCancel }: { onCancel: () => void }) {
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const { register, handleSubmit, setError: setFieldError, formState: { errors, isSubmitting } } =
    useForm<WorkerForm>({ resolver: zodResolver(workerSchema) })

  const onSubmit = async (v: WorkerForm) => {
    setError(null)
    try {
      const w = await workersApi.create({ ...clean(v), fullName: v.fullName, taxId: v.taxId })
      navigate(`/panel/trabajadores/${w.id}`, { state: { created: true } })
    } catch (e) {
      setError(applyServerError(e, setFieldError, WORKER_ERRORS))
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate aria-label="Nuevo trabajador"
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-5 sm:grid-cols-2">
      <h2 className="text-lg font-medium sm:col-span-2">Nuevo trabajador</h2>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <WorkerFields register={register} errors={errors} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Guardando…' : 'Crear trabajador'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

export function WorkerFields({ register, errors }: { register: UseFormRegister<WorkerForm>; errors: FieldErrors<WorkerForm> }) {
  return (
    <>
      <TextField label="Nombre completo" error={errors.fullName?.message} {...register('fullName')} />
      <TextField label="Identificación" hint="DNI, NIE, pasaporte, cédula u otro documento." error={errors.taxId?.message} {...register('taxId')} />
      <TextField label="Teléfono" type="tel" inputMode="tel" error={errors.phone?.message} {...register('phone')} />
      <TextField label="Correo electrónico" type="email" hint="Necesario para darle acceso a la app."
        error={errors.email?.message} {...register('email')} />
      <TextField label="Dirección" error={errors.address?.message} {...register('address')} />
      <TextField label="Localidad" error={errors.city?.message} {...register('city')} />
      <TextField label="Notas internas" className="sm:col-span-2" hint="No las ve el trabajador."
        error={errors.notes?.message} {...register('notes')} />
    </>
  )
}
