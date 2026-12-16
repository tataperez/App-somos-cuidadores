import { zodResolver } from '@hookform/resolvers/zod'
import { useCallback, useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { clientsApi } from '../../api/records'
import { ApiError } from '../../api/client'
import type { ClientSummary, Page, RecordStatus } from '../../api/types'
import { applyServerError, clean, Pagination, SearchBox, StatusBadge, useLatest } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'
import { clientSchema, type ClientForm } from './schemas'

export default function ClientsPage() {
  const [q, setQ] = useState('')
  const [status, setStatus] = useState<RecordStatus | ''>('ACTIVO')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<Page<ClientSummary> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  const latest = useLatest()
  const load = useCallback(async () => {
    const isLatest = latest()
    try {
      const result = await clientsApi.search({ q, status, page })
      if (!isLatest()) return // llegó tarde: ya hay una búsqueda más reciente
      setData(result)
      setError(null)
    } catch (e) {
      if (!isLatest()) return
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los clientes.')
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
        <h1 className="text-2xl font-semibold">Clientes</h1>
        {!creating && <Button onClick={() => setCreating(true)}>Nuevo cliente</Button>}
      </div>

      {creating && <NewClientForm onCancel={() => setCreating(false)} />}

      <div className="flex flex-wrap items-end gap-3">
        <SearchBox value={q} onChange={onSearch} placeholder="Nombre, identificación, teléfono o persona atendida" />
        <SelectField label="Estado" className="w-40" value={status}
          onChange={(e) => { setStatus(e.target.value as RecordStatus | ''); setPage(0) }}>
          <option value="ACTIVO">Activos</option>
          <option value="INACTIVO">Inactivos</option>
          <option value="">Todos</option>
        </SelectField>
      </div>

      {error && <Alert>{error}</Alert>}
      {!data && !error && <p>Cargando…</p>}
      {data && data.content.length === 0 && (
        <p className="rounded-md border border-ink/10 bg-white p-4 text-ink/70">
          {q ? 'No hay clientes que coincidan con la búsqueda.' : 'Todavía no hay clientes. Crea el primero.'}
        </p>
      )}
      {data && data.content.length > 0 && (
        <ul aria-label="Lista de clientes" className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white">
          {data.content.map((c) => (
            <li key={c.id}>
              <Link to={`/panel/clientes/${c.id}`}
                className="flex flex-wrap items-center justify-between gap-2 p-4 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand">
                <span className="min-w-0">
                  <span className="block font-medium">{c.fullName}</span>
                  <span className="block text-sm text-ink/70">
                    {[c.taxId, c.phone, c.email].filter(Boolean).join(' · ') || 'Sin datos de contacto'}
                  </span>
                </span>
                <span className="flex items-center gap-3 text-sm">
                  <span className="text-ink/70">
                    {c.activeRecipients === 1 ? '1 persona atendida' : `${c.activeRecipients} personas atendidas`}
                  </span>
                  <StatusBadge status={c.status} />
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

function NewClientForm({ onCancel }: { onCancel: () => void }) {
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const { register, handleSubmit, setError: setFieldError, formState: { errors, isSubmitting } } =
    useForm<ClientForm>({ resolver: zodResolver(clientSchema) })

  const onSubmit = async (v: ClientForm) => {
    setError(null)
    try {
      const c = await clientsApi.create(clean(v))
      navigate(`/panel/clientes/${c.id}`, { state: { created: true } })
    } catch (e) {
      setError(applyServerError(e, setFieldError, {
        'nif-invalido': 'taxId', 'nif-duplicado': 'taxId', 'email-invalido': 'email', 'telefono-invalido': 'phone',
        'email-obligatorio-para-avisos': 'email',
      }))
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate aria-label="Nuevo cliente"
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-5 sm:grid-cols-2">
      <h2 className="text-lg font-medium sm:col-span-2">Nuevo cliente</h2>
      <p className="text-sm text-ink/70 sm:col-span-2">
        Quien contrata y paga. Después podrás añadir la persona o personas atendidas.
      </p>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <ClientFields register={register} errors={errors} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Guardando…' : 'Crear cliente'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

export function ClientFields({ register, errors }: {
  register: ReturnType<typeof useForm<ClientForm>>['register']
  errors: ReturnType<typeof useForm<ClientForm>>['formState']['errors']
}) {
  return (
    <>
      <TextField label="Nombre completo o razón social" error={errors.fullName?.message} {...register('fullName')} />
      <TextField label="Identificación" hint="Opcional. DNI, NIE, CIF, pasaporte u otro documento."
        error={errors.taxId?.message} {...register('taxId')} />
      <TextField label="Teléfono" type="tel" inputMode="tel" error={errors.phone?.message} {...register('phone')} />
      <TextField label="Correo electrónico" type="email" error={errors.email?.message} {...register('email')} />
      <TextField label="Dirección de facturación" className="sm:col-span-2"
        error={errors.billingAddress?.message} {...register('billingAddress')} />
      <TextField label="Notas" className="sm:col-span-2" error={errors.notes?.message} {...register('notes')} />
      <label className="flex min-h-11 cursor-pointer items-start gap-3 rounded-xl border border-line bg-white p-3 sm:col-span-2">
        <input type="checkbox" className="mt-1 h-5 w-5 shrink-0 accent-brand" {...register('notifyCompletionEmail')} />
        <span>
          <span className="block font-medium">Avisarle por correo al finalizar cada servicio</span>
          <span className="block text-sm text-muted">
            Solo si el cliente lo ha pedido. Recibirá quién hizo el servicio, la fecha y la hora real de finalización.
          </span>
        </span>
      </label>
    </>
  )
}
