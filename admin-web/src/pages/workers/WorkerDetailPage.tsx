import { zodResolver } from '@hookform/resolvers/zod'
import { useCallback, useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useLocation, useParams } from 'react-router'
import { z } from 'zod'
import { ApiError } from '../../api/client'
import { absencesApi, workersApi } from '../../api/records'
import { QUALIFICATION_LABEL, type QualificationType, type Worker } from '../../api/types'
import { useAuth } from '../../auth/AuthProvider'
import { applyServerError, clean, Section, StatusBadge, timeMadrid, todayMadrid } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'
import ProvisionalPasswordField from '../../components/ProvisionalPasswordField'
import { generateProvisionalPassword } from '../../lib/provisionalPassword'
import { passwordRule } from '../AccountPage'
import { workerSchema, type WorkerForm } from '../clients/schemas'
import { WORKER_ERRORS, WorkerFields } from './WorkersPage'
import {
  AbsenceFormCard, AbsenceList, AvailabilityEditor, AvailabilityView, QualificationList,
} from './shared'

type Panel = 'edit' | 'access' | 'qualification' | 'availability' | 'absence' | null

export default function WorkerDetailPage() {
  const { id = '' } = useParams()
  const location = useLocation()
  const { can } = useAuth()
  const [worker, setWorker] = useState<Worker | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(
    (location.state as { created?: boolean } | null)?.created ? 'Trabajador creado.' : null,
  )
  const [panel, setPanel] = useState<Panel>(null)
  const [confirmWelcome, setConfirmWelcome] = useState(false)
  // Contraseña provisional recién generada: se muestra una sola vez para poder dictarla si el correo no llega
  const [provisional, setProvisional] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setWorker(await workersApi.get(id))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cargar el trabajador.')
    }
  }, [id])

  useEffect(() => {
    void load()
  }, [load])

  const saved = (w: Worker, text: string) => {
    setWorker(w)
    setMessage(text)
    setError(null)
    setPanel(null)
  }
  const act = async (fn: () => Promise<Worker | unknown>, text: string) => {
    try {
      const r = await fn()
      if (r && typeof r === 'object' && 'qualifications' in r) saved(r as Worker, text)
      else {
        setMessage(text)
        await load()
      }
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo completar la acción.')
    }
  }

  if (error && !worker) return <Alert>{error}</Alert>
  if (!worker) return <p>Cargando…</p>

  const active = worker.status === 'ACTIVO'

  return (
    <div className="space-y-5">
      <Link to="/panel/trabajadores" className="text-sm text-brand underline">← Volver a trabajadores</Link>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">{worker.fullName}</h1>
        <StatusBadge status={worker.status} />
      </div>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}

      <Section title="Ficha" actions={panel !== 'edit' && (
        <div className="flex flex-wrap gap-2">
          <Button variant="secondary" onClick={() => setPanel('edit')}>Editar</Button>
          <Button variant={active ? 'danger' : 'secondary'}
            onClick={() => void act(() => workersApi.setStatus(worker.id, active ? 'INACTIVO' : 'ACTIVO'),
              active ? 'Trabajador dado de baja. Su acceso a la app queda desactivado.' : 'Trabajador dado de alta de nuevo.')}>
            {active ? 'Dar de baja' : 'Dar de alta'}
          </Button>
        </div>
      )}>
        {panel === 'edit' ? (
          <EditWorkerForm worker={worker} onCancel={() => setPanel(null)} onSaved={(w) => saved(w, 'Ficha guardada.')} />
        ) : (
          <dl className="grid gap-x-6 gap-y-2 sm:grid-cols-[auto_1fr]">
            <dt className="text-ink/70">Identificación</dt><dd>{worker.taxId}</dd>
            <dt className="text-ink/70">Teléfono</dt><dd>{worker.phone ?? '—'}</dd>
            <dt className="text-ink/70">Correo</dt><dd className="break-all">{worker.email ?? '—'}</dd>
            <dt className="text-ink/70">Dirección</dt><dd>{[worker.address, worker.city].filter(Boolean).join(', ') || '—'}</dd>
            <dt className="text-ink/70">Notas internas</dt><dd className="whitespace-pre-line">{worker.notes ?? '—'}</dd>
          </dl>
        )}
      </Section>

      <Section title="Acceso a la aplicación">
        {worker.hasAccess ? (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="space-y-1">
              <p>Tiene acceso con su correo <span className="break-all font-medium">{worker.email}</span>.</p>
              <WelcomeStatus worker={worker} />
            </div>
            {/* Correo con la app, su usuario y una contraseña provisional nueva (la anterior deja de servir) */}
            {confirmWelcome ? (
              <div className="w-full space-y-2 rounded-md bg-amber-50 p-3 text-sm">
                <p>
                  Se le enviará por correo una <strong>contraseña provisional nueva</strong> y la actual dejará de
                  funcionar. Al entrar, la app le pedirá que la cambie.
                </p>
                <div className="flex flex-wrap gap-2">
                  <Button onClick={() => {
                    setConfirmWelcome(false)
                    void workersApi.sendWelcome(worker.id).then((r) => {
                      setProvisional(r.provisionalPassword)
                      saved(r.worker, `Bienvenida enviada a ${worker.email} con una contraseña provisional nueva. La anterior ya no sirve.`)
                    }).catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudo enviar la bienvenida.'))
                  }}>Sí, enviar contraseña nueva</Button>
                  <Button variant="secondary" onClick={() => setConfirmWelcome(false)}>Cancelar</Button>
                </div>
              </div>
            ) : (
              <Button variant="secondary" disabled={!active} onClick={() => setConfirmWelcome(true)}>
                Enviar correo de bienvenida
              </Button>
            )}
            {provisional && (
              <div role="status" className="w-full space-y-2 rounded-xl border-2 border-warn-line bg-warn-bg p-4">
                <p className="font-semibold">Contraseña provisional nueva</p>
                <p className="select-all rounded-lg bg-white px-3 py-2 font-mono text-lg tracking-wider" aria-label="Contraseña provisional">
                  {provisional}
                </p>
                <p className="text-sm text-muted">
                  Va en el correo, pero si no le llega díctasela por teléfono (con los guiones). Es la única vez que se
                  muestra: la anterior ya no sirve. Al entrar, la app le pedirá elegir una propia.
                </p>
                <Button variant="secondary" onClick={() => setProvisional(null)}>Ya se la he comunicado</Button>
              </div>
            )}
          </div>
        ) : panel === 'access' ? (
          <GrantAccessForm worker={worker} onCancel={() => setPanel(null)}
            onSaved={(w, password) => { setProvisional(password); saved(w, w.emailConfigured === false
              ? `Acceso creado. El envío de correos no está configurado: comunícale tú el correo y la contraseña inicial. Al entrar, la app le pedirá cambiarla.`
              : `Acceso creado. ${w.fullName} recibirá un correo de bienvenida con su usuario y la contraseña indicada; al entrar, la app le pedirá cambiarla. Comprueba abajo que el correo sale.`) }} />
        ) : (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <p className="text-ink/70">Todavía no puede entrar en la aplicación.</p>
            {can('USUARIOS_GESTIONAR') ? (
              <Button disabled={!active} onClick={() => setPanel('access')}>Dar acceso a la app</Button>
            ) : (
              <p className="text-sm text-ink/60">Pide a la administración que le dé acceso.</p>
            )}
          </div>
        )}
      </Section>

      <Section title="Habilitaciones" actions={panel !== 'qualification' && (
        <Button variant="secondary" onClick={() => setPanel('qualification')}>Añadir</Button>
      )}>
        {panel === 'qualification' && (
          <QualificationForm onCancel={() => setPanel(null)}
            onSubmit={async (q) => saved(await workersApi.addQualification(worker.id, q), 'Habilitación añadida.')} />
        )}
        <QualificationList items={worker.qualifications} actions={(q) => (
          <Button variant="secondary" aria-label={`Eliminar ${QUALIFICATION_LABEL[q.type]}`}
            onClick={() => void act(() => workersApi.removeQualification(worker.id, q.id), 'Habilitación eliminada.')}>
            Eliminar
          </Button>
        )} />
      </Section>

      <Section title="Disponibilidad semanal" actions={panel !== 'availability' && (
        <Button variant="secondary" onClick={() => setPanel('availability')}>Editar</Button>
      )}>
        {panel === 'availability' ? (
          <AvailabilityEditor initial={worker.availability} onCancel={() => setPanel(null)}
            onSave={async (slots) => saved(await workersApi.setAvailability(worker.id, slots), 'Disponibilidad guardada.')} />
        ) : (
          <AvailabilityView slots={worker.availability} />
        )}
      </Section>

      <Section title="Ausencias" actions={panel !== 'absence' && (
        <Button variant="secondary" onClick={() => setPanel('absence')}>Registrar ausencia</Button>
      )}>
        {panel === 'absence' && (
          <AbsenceFormCard title="Registrar ausencia (queda aprobada)" submitLabel="Registrar" allowPast
            onCancel={() => setPanel(null)}
            onSubmit={async (a) => saved(await workersApi.registerAbsence(worker.id, a), 'Ausencia registrada.')} />
        )}
        <AbsenceList absences={worker.absences} empty="Sin ausencias vigentes ni recientes." actions={(a) => (
          <>
            {a.status === 'SOLICITADA' && (
              <>
                <Button onClick={() => void act(() => absencesApi.approve(a.id), 'Ausencia aprobada.')}>Aprobar</Button>
                <Button variant="danger" onClick={() => void act(() => absencesApi.reject(a.id), 'Ausencia rechazada.')}>Rechazar</Button>
              </>
            )}
            {a.status === 'APROBADA' && (
              <Button variant="secondary" onClick={() => void act(() => absencesApi.cancel(a.id), 'Ausencia cancelada.')}>Cancelar</Button>
            )}
          </>
        )} />
      </Section>
    </div>
  )
}

function EditWorkerForm({ worker, onCancel, onSaved }: { worker: Worker; onCancel: () => void; onSaved: (w: Worker) => void }) {
  const [error, setError] = useState<string | null>(null)
  const { register, handleSubmit, setError: setFieldError, formState: { errors, isSubmitting } } = useForm<WorkerForm>({
    resolver: zodResolver(workerSchema),
    defaultValues: {
      fullName: worker.fullName, taxId: worker.taxId, email: worker.email ?? '', phone: worker.phone ?? '',
      address: worker.address ?? '', city: worker.city ?? '', notes: worker.notes ?? '',
    },
  })
  const onSubmit = async (v: WorkerForm) => {
    setError(null)
    try {
      onSaved(await workersApi.update(worker.id, worker.version, { ...clean(v), fullName: v.fullName, taxId: v.taxId }))
    } catch (e) {
      setError(applyServerError(e, setFieldError, WORKER_ERRORS))
    }
  }
  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate aria-label="Editar trabajador" className="grid gap-4 sm:grid-cols-2">
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <WorkerFields register={register} errors={errors} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>Guardar</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function GrantAccessForm({ worker, onCancel, onSaved }: {
  worker: Worker
  onCancel: () => void
  onSaved: (w: Worker, password: string) => void
}) {
  const [password, setPassword] = useState(() => generateProvisionalPassword())
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  if (!worker.email) {
    return <Alert>Añade primero un correo electrónico en la ficha: será su usuario para entrar.</Alert>
  }
  return (
    <form className="flex flex-wrap items-end gap-3" aria-label="Dar acceso" onSubmit={async (e) => {
      e.preventDefault()
      const check = passwordRule.safeParse(password)
      if (!check.success) {
        setError(check.error.issues[0]?.message ?? 'Contraseña no válida')
        return
      }
      setBusy(true)
      setError(null)
      try {
        onSaved(await workersApi.grantAccess(worker.id, password), password)
      } catch (err) {
        setError(err instanceof ApiError ? err.message : 'No se pudo crear el acceso.')
      } finally {
        setBusy(false)
      }
    }}>
      <p className="w-full text-sm text-ink/70">
        Usuario: <span className="font-medium">{worker.email}</span>. Le llegará un correo de bienvenida con su usuario
        y esta contraseña provisional; al entrar por primera vez, la app le pedirá que la cambie.
      </p>
      <ProvisionalPasswordField label="Contraseña inicial" className="w-full" value={password}
        onChange={(e) => setPassword(e.target.value)} onGenerate={() => setPassword(generateProvisionalPassword())}
        error={error ?? undefined} />
      <Button type="submit" disabled={busy}>Crear acceso</Button>
      <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
    </form>
  )
}

const qualificationSchema = z
  .object({
    type: z.enum(['TITULO_TAPSD', 'CERTIFICADO_SOCIOSANITARIO', 'TCAE', 'PRIMEROS_AUXILIOS', 'MANIPULADOR_ALIMENTOS',
      'CARNE_CONDUCIR', 'OTRA']),
    description: z.string().trim().max(200).optional(),
    issuedOn: z.string().optional(),
    expiresOn: z.string().optional(),
  })
  .refine((v) => v.type !== 'OTRA' || !!v.description, { path: ['description'], message: 'Describe la habilitación' })
  .refine((v) => !v.issuedOn || !v.expiresOn || v.expiresOn >= v.issuedOn,
    { path: ['expiresOn'], message: 'No puede ser anterior a la obtención' })
type QualificationForm = z.infer<typeof qualificationSchema>

function QualificationForm({ onSubmit, onCancel }: {
  onSubmit: (q: { type: QualificationType; description?: string; issuedOn?: string | null; expiresOn?: string | null }) => Promise<void>
  onCancel: () => void
}) {
  const [error, setError] = useState<string | null>(null)
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<QualificationForm>({
    resolver: zodResolver(qualificationSchema), defaultValues: { type: 'TITULO_TAPSD' },
  })
  return (
    <form noValidate aria-label="Nueva habilitación" className="mb-4 grid gap-4 rounded-md border border-brand/30 p-4 sm:grid-cols-2"
      onSubmit={handleSubmit(async (v) => {
        setError(null)
        try {
          await onSubmit({ type: v.type, description: v.description || undefined, issuedOn: v.issuedOn || null,
            expiresOn: v.expiresOn || null })
        } catch (e) {
          setError(e instanceof ApiError ? e.message : 'No se pudo guardar.')
        }
      })}>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <SelectField label="Tipo" className="sm:col-span-2" {...register('type')}>
        {(Object.keys(QUALIFICATION_LABEL) as QualificationType[]).map((t) => (
          <option key={t} value={t}>{QUALIFICATION_LABEL[t]}</option>
        ))}
      </SelectField>
      <TextField label="Descripción" className="sm:col-span-2" hint="Obligatoria si el tipo es «Otra»."
        error={errors.description?.message} {...register('description')} />
      <TextField label="Fecha de obtención" type="date" max={todayMadrid()} {...register('issuedOn')} />
      <TextField label="Caduca el" type="date" error={errors.expiresOn?.message} {...register('expiresOn')} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>Añadir</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

/** Si el último correo de bienvenida salió de verdad: así la oficina no da por recibido lo que no llegó. */
function WelcomeStatus({ worker }: { worker: Worker }) {
  const e = worker.welcomeEmail
  // El motivo técnico sin el nombre de la excepción («IllegalStateException: …»)
  const reason = e?.lastError?.replace(/^[A-Za-z.]*Exception:\s*/, '')
  if (!e) {
    return worker.emailConfigured === false
      ? <p className="text-sm text-warn">El envío de correos no está configurado: comunícale la contraseña en persona o por teléfono.</p>
      : null
  }
  const when = (iso: string) => `${new Date(iso).toLocaleDateString('es-ES', { timeZone: 'Europe/Madrid', day: 'numeric', month: 'numeric' })} a las ${timeMadrid(iso)}`
  if (e.status === 'ENVIADO' && e.sentAt) {
    return <p className="text-sm text-ok">Correo de bienvenida enviado el {when(e.sentAt)}. Si no lo ve, que mire en «correo no deseado».</p>
  }
  if (e.status === 'PENDIENTE') {
    return e.lastError
      ? <p className="text-sm font-medium text-warn">El correo de bienvenida aún no ha salido: el servidor de correo falla ({reason}). Se sigue reintentando; si urge, dicta la contraseña.</p>
      : <p className="text-sm text-muted">Correo de bienvenida en cola de envío (pedido el {when(e.requestedAt)}).</p>
  }
  return (
    <p className="text-sm font-medium text-alert">
      El correo de bienvenida no se pudo enviar{reason ? ` (${reason})` : ''}. Reenvíalo y dicta la contraseña provisional que aparecerá.
    </p>
  )
}
