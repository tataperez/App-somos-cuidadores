import { zodResolver } from '@hookform/resolvers/zod'
import { useCallback, useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { clientsApi } from '../../api/records'
import type { CareRecipient, Client } from '../../api/types'
import { applyServerError, clean, formatDay, Section, StatusBadge, todayMadrid } from '../../components/common'
import { Alert, Button, TextArea, TextField } from '../../components/ui'
import { ClientFields } from './ClientsPage'
import { clientSchema, recipientSchema, type ClientForm, type RecipientForm } from './schemas'

function age(birthDate: string | null): string {
  if (!birthDate) return ''
  const [y, m, d] = birthDate.split('-').map(Number)
  const [ty, tm, td] = todayMadrid().split('-').map(Number)
  const years = ty - y - (tm < m || (tm === m && td < d) ? 1 : 0)
  return `${years} años`
}

export default function ClientDetailPage() {
  const { id = '' } = useParams()
  const location = useLocation()
  const [client, setClient] = useState<Client | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(
    (location.state as { created?: boolean } | null)?.created ? 'Cliente creado. Añade ahora la persona atendida.' : null,
  )
  const [editing, setEditing] = useState(false)
  const [recipientForm, setRecipientForm] = useState<CareRecipient | 'new' | null>(null)

  const load = useCallback(async () => {
    try {
      setClient(await clientsApi.get(id))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cargar el cliente.')
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  const saved = (c: Client, text: string) => {
    setClient(c)
    setMessage(text)
    setEditing(false)
    setRecipientForm(null)
  }

  const toggleStatus = async () => {
    if (!client) return
    try {
      const next = client.status === 'ACTIVO' ? 'INACTIVO' : 'ACTIVO'
      saved(await clientsApi.setStatus(client.id, next), next === 'ACTIVO' ? 'Cliente reactivado.' : 'Cliente desactivado.')
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cambiar el estado.')
    }
  }

  if (error && !client) return <Alert>{error}</Alert>
  if (!client) return <p>Cargando…</p>

  return (
    <div className="space-y-5">
      <Link to="/panel/clientes" className="text-sm text-brand underline">← Volver a clientes</Link>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">{client.fullName}</h1>
        <StatusBadge status={client.status} />
      </div>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}

      <Section title="Datos del cliente" actions={!editing && (
        <div className="flex flex-wrap gap-2">
          <Button variant="secondary" onClick={() => setEditing(true)}>Editar</Button>
          <Button variant={client.status === 'ACTIVO' ? 'danger' : 'secondary'} onClick={() => void toggleStatus()}>
            {client.status === 'ACTIVO' ? 'Desactivar' : 'Reactivar'}
          </Button>
        </div>
      )}>
        {editing ? (
          <EditClientForm client={client} onCancel={() => setEditing(false)}
            onSaved={(c) => saved(c, 'Datos del cliente guardados.')} />
        ) : (
          <dl className="grid gap-x-6 gap-y-2 sm:grid-cols-[auto_1fr]">
            <dt className="text-ink/70">DNI / NIE / CIF</dt><dd>{client.taxId ?? '—'}</dd>
            <dt className="text-ink/70">Teléfono</dt><dd>{client.phone ?? '—'}</dd>
            <dt className="text-ink/70">Correo</dt><dd className="break-all">{client.email ?? '—'}</dd>
            <dt className="text-ink/70">Facturación</dt><dd>{client.billingAddress ?? '—'}</dd>
            <dt className="text-ink/70">Notas</dt><dd className="whitespace-pre-line">{client.notes ?? '—'}</dd>
            <dt className="text-ink/70">Aviso al finalizar</dt>
            <dd>{client.notifyCompletionEmail ? 'Sí, por correo' : 'No'}</dd>
          </dl>
        )}
      </Section>

      <Section title="Personas atendidas" actions={recipientForm === null && (
        <Button onClick={() => setRecipientForm('new')}>Añadir persona atendida</Button>
      )}>
        {recipientForm !== null && (
          <RecipientEditor client={client} recipient={recipientForm === 'new' ? null : recipientForm}
            onCancel={() => setRecipientForm(null)}
            onSaved={(c) => saved(c, recipientForm === 'new' ? 'Persona atendida añadida.' : 'Datos guardados.')} />
        )}
        {client.recipients.length === 0 && recipientForm === null && (
          <p className="text-ink/70">Aún no hay personas atendidas. Puede ser el propio cliente u otra persona.</p>
        )}
        <ul className="divide-y divide-ink/10">
          {client.recipients.map((r) => (
            <li key={r.id} className="py-3">
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div className="min-w-0">
                  <p className="font-medium">
                    {r.fullName} {r.birthDate && <span className="font-normal text-ink/70">· {age(r.birthDate)}</span>}
                  </p>
                  <p className="text-sm text-ink/70">
                    {[r.address, r.postalCode, r.city].filter(Boolean).join(', ')}
                    {r.phone && ` · ${r.phone}`}
                  </p>
                  {r.birthDate && <p className="text-sm text-ink/60">Nacimiento: {formatDay(r.birthDate)}</p>}
                  {r.careNotes && (
                    <p className="mt-1 whitespace-pre-line rounded bg-paper p-2 text-sm">
                      <span className="font-medium">Notas de cuidado: </span>{r.careNotes}
                    </p>
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <StatusBadge status={r.status} />
                  <Button variant="secondary" onClick={() => setRecipientForm(r)}>Editar</Button>
                  <Button variant="secondary" onClick={async () => {
                    try {
                      const next = r.status === 'ACTIVO' ? 'INACTIVO' : 'ACTIVO'
                      saved(await clientsApi.setRecipientStatus(client.id, r.id, next),
                        `${r.fullName}: ${next === 'ACTIVO' ? 'reactivada' : 'desactivada'}.`)
                    } catch (e) {
                      setError(e instanceof ApiError ? e.message : 'No se pudo cambiar el estado.')
                    }
                  }}>
                    {r.status === 'ACTIVO' ? 'Desactivar' : 'Reactivar'}
                  </Button>
                </div>
              </div>
            </li>
          ))}
        </ul>
      </Section>
    </div>
  )
}

function EditClientForm({ client, onCancel, onSaved }: {
  client: Client
  onCancel: () => void
  onSaved: (c: Client) => void
}) {
  const [error, setError] = useState<string | null>(null)
  const { register, handleSubmit, setError: setFieldError, formState: { errors, isSubmitting } } =
    useForm<ClientForm>({
      resolver: zodResolver(clientSchema),
      defaultValues: {
        fullName: client.fullName, taxId: client.taxId ?? '', email: client.email ?? '', phone: client.phone ?? '',
        billingAddress: client.billingAddress ?? '', notes: client.notes ?? '',
        notifyCompletionEmail: client.notifyCompletionEmail ?? false,
      },
    })
  const onSubmit = async (v: ClientForm) => {
    setError(null)
    try {
      onSaved(await clientsApi.update(client.id, client.version, clean(v)))
    } catch (e) {
      setError(applyServerError(e, setFieldError, {
        'nif-invalido': 'taxId', 'nif-duplicado': 'taxId', 'email-invalido': 'email', 'telefono-invalido': 'phone',
        'email-obligatorio-para-avisos': 'email',
      }))
    }
  }
  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate aria-label="Editar cliente" className="grid gap-4 sm:grid-cols-2">
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <ClientFields register={register} errors={errors} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>Guardar</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function RecipientEditor({ client, recipient, onCancel, onSaved }: {
  client: Client
  recipient: CareRecipient | null
  onCancel: () => void
  onSaved: (c: Client) => void
}) {
  const [error, setError] = useState<string | null>(null)
  const { register, handleSubmit, setValue, setError: setFieldError, formState: { errors, isSubmitting } } =
    useForm<RecipientForm>({
      resolver: zodResolver(recipientSchema),
      defaultValues: {
        fullName: recipient?.fullName ?? '', birthDate: recipient?.birthDate ?? '', phone: recipient?.phone ?? '',
        address: recipient?.address ?? '', postalCode: recipient?.postalCode ?? '', city: recipient?.city ?? '',
        careNotes: recipient?.careNotes ?? '',
      },
    })

  const onSubmit = async (v: RecipientForm) => {
    setError(null)
    const body = { ...clean(v), birthDate: v.birthDate || null, fullName: v.fullName, address: v.address }
    try {
      onSaved(recipient
        ? await clientsApi.updateRecipient(client.id, recipient.id, recipient.version, body)
        : await clientsApi.addRecipient(client.id, body))
    } catch (e) {
      setError(applyServerError(e, setFieldError, {
        'fecha-nacimiento-invalida': 'birthDate', 'codigo-postal-invalido': 'postalCode', 'telefono-invalido': 'phone',
      }))
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate aria-label="Persona atendida"
      className="mb-4 grid gap-4 rounded-md border border-brand/30 p-4 sm:grid-cols-2">
      <h3 className="font-medium sm:col-span-2">{recipient ? `Editar: ${recipient.fullName}` : 'Nueva persona atendida'}</h3>
      {!recipient && (
        <div className="sm:col-span-2">
          <Button type="button" variant="secondary" onClick={() => {
            setValue('fullName', client.fullName)
            setValue('phone', client.phone ?? '')
            setValue('address', client.billingAddress ?? '')
          }}>
            Es el propio cliente
          </Button>
        </div>
      )}
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <TextField label="Nombre completo" error={errors.fullName?.message} {...register('fullName')} />
      <TextField label="Fecha de nacimiento" type="date" max={todayMadrid()} error={errors.birthDate?.message}
        {...register('birthDate')} />
      <TextField label="Dirección donde se presta el servicio" className="sm:col-span-2"
        error={errors.address?.message} {...register('address')} />
      <TextField label="Código postal" inputMode="numeric" error={errors.postalCode?.message} {...register('postalCode')} />
      <TextField label="Localidad" error={errors.city?.message} {...register('city')} />
      <TextField label="Teléfono" type="tel" inputMode="tel" error={errors.phone?.message} {...register('phone')} />
      <TextArea label="Notas de cuidado" className="sm:col-span-2"
        hint="Dato de salud: solo lo ve el personal autorizado y no se copia al registro de auditoría."
        error={errors.careNotes?.message} {...register('careNotes')} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>{recipient ? 'Guardar' : 'Añadir'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}
