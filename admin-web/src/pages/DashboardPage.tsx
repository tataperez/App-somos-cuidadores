import { useEffect, useState, type ComponentType, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/client'
import { reportsApi, servicesApi } from '../api/records'
import { ROLE_LABEL, type Dashboard, type ServiceSummary } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { addDays, timeMadrid, todayMadrid } from '../components/common'
import ConnectionStatus from '../components/ConnectionStatus'
import {
  AlertCircleIcon, AlertTriangleIcon, CalendarClockIcon, CalendarIcon, CalendarOffIcon, CircleCheckIcon, CircleXIcon, ClockIcon,
  ChevronRightIcon, EuroIcon, FileTextIcon, RouteIcon, TimerIcon, UserXIcon, WalletIcon,
} from '../components/icons'
import StackedBars, { SERIES_COLORS } from '../components/StackedBars'
import { Alert, buttonClass, PageHeader } from '../components/ui'
import { eur, hoursDecimal } from './billing/format'
import { ServiceStatusBadge } from './services/ServicesPage'

const WEEKDAY = new Intl.DateTimeFormat('es-ES', { weekday: 'short', day: 'numeric', timeZone: 'UTC' })
const LONG_DAY = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const utc = (day: string) => new Date(`${day}T00:00:00Z`)

/** Inicio de la oficina: hoy, lo que hay que resolver, los próximos servicios, los cobros y el mes en curso. */
export default function DashboardPage() {
  const { user, can } = useAuth()
  const office = can('SERVICIOS_GESTIONAR')
  const [d, setD] = useState<Dashboard | null>(null)
  const [conflicts, setConflicts] = useState<number | null>(null)
  const [next, setNext] = useState<ServiceSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!office) return
    let cancelled = false
    const today = todayMadrid()
    reportsApi.dashboard().then((r) => !cancelled && setD(r))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudo cargar el resumen.'))
    servicesApi.conflicts(today, addDays(today, 30))
      .then((c) => !cancelled && setConflicts(c.length)).catch(() => undefined)
    // Próximos servicios: los de hoy y mañana que aún no han terminado (la misma búsqueda de la lista de servicios)
    servicesApi.search({ from: today, to: addDays(today, 1), size: 50 })
      .then((p) => {
        if (cancelled) return
        const now = Date.now()
        setNext(p.content.filter((s) => s.status !== 'CANCELADO' && s.status !== 'REALIZADO' && new Date(s.end).getTime() > now).slice(0, 6))
      })
      .catch(() => !cancelled && setNext([]))
    return () => {
      cancelled = true
    }
  }, [office])

  const punctuality = d && d.month.withCheckIn > 0 ? Math.round((d.month.punctual / d.month.withCheckIn) * 100) : null
  const todayLabel = LONG_DAY.format(utc(d?.date ?? todayMadrid()))
  return (
    <div className="animate-page-in space-y-8">
      <PageHeader title={`Hola, ${user?.fullName ?? ''}`}
        description={<>{user && ROLE_LABEL[user.role]} · <span className="first-letter:uppercase">{todayLabel}</span></>}
        actions={office && (
          <>
            <Link to="/panel/servicios?vista=semana" className={buttonClass('secondary')}><CalendarIcon className="h-5 w-5 text-muted" />Agenda semanal</Link>
            <Link to="/panel/servicios" className={buttonClass('primary')}>Ir a servicios</Link>
          </>
        )} />
      {error && <Alert>{error}</Alert>}
      {office && !d && !error && <p className="text-muted">Cargando el resumen…</p>}
      {d && (
        <>
          <Group title={`Hoy, ${todayLabel}`} heading="Hoy">
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}`} label="Servicios" icon={CalendarIcon} value={d.today.total}
              detail={`${d.today.done} realizados · ${d.today.inProgress} en curso`} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=ASIGNADO`} label="Asignados sin fichar" icon={ClockIcon}
              value={d.today.notCheckedIn} detail="Debían haber empezado hace más de 15 min" highlight={d.today.notCheckedIn > 0} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=PENDIENTE`} label="Sin asignar hoy" icon={UserXIcon}
              value={d.today.unassigned} highlight={d.today.unassigned > 0} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=CANCELADO`} label="Cancelados hoy" icon={CircleXIcon} value={d.today.cancelled} />
          </Group>

          <div className="grid gap-6 xl:grid-cols-3">
            <section className="card min-w-0 p-5 sm:p-6 xl:col-span-2" aria-label="Carga de los próximos 14 días">
              <StackedBars title="Servicios de los próximos 14 días"
                series={[{ name: 'Realizados', color: SERIES_COLORS.done }, { name: 'Asignados', color: SERIES_COLORS.assigned },
                  { name: 'Sin asignar', color: SERIES_COLORS.unassigned }]}
                data={d.load.map((l) => ({ label: WEEKDAY.format(utc(l.day)), title: LONG_DAY.format(utc(l.day)),
                  values: [l.done, l.assigned, l.unassigned] }))} />
            </section>

            <section aria-label="Por resolver" className="card flex min-w-0 flex-col p-2">
              <h2 className="px-4 pt-4 pb-2 text-[1.05rem] font-semibold">Por resolver</h2>
              <ul className="divide-y divide-line">
                {conflicts !== null && conflicts > 0 && (
                  <Task to="/panel/servicios/conflictos" label="Conflictos de agenda" icon={AlertTriangleIcon} value={conflicts} highlight />
                )}
                <Task to="/panel/servicios?status=PENDIENTE" label="Sin asignar (7 días)" icon={CalendarClockIcon} value={d.upcoming.unassigned}
                  detail={d.upcoming.openOffers > 0 ? `${d.upcoming.openOffers} ofrecidos esperando respuesta` : undefined}
                  highlight={d.upcoming.unassigned > 0} />
                <Task to="/panel/kilometros" label="Km por revisar (30 días)" icon={RouteIcon} value={d.reviews.kmPending} highlight={d.reviews.kmPending > 0} />
                {can('TRABAJADORES_GESTIONAR') && (
                  <Task to="/panel/ausencias" label="Ausencias por decidir" icon={CalendarOffIcon} value={d.reviews.absencesPending}
                    highlight={d.reviews.absencesPending > 0} />
                )}
                {can('LIQUIDACIONES_GESTIONAR') && (
                  <Task to="/panel/liquidaciones?status=BORRADOR" label="Liquidaciones en borrador" icon={FileTextIcon} value={d.reviews.settlementsDraft} />
                )}
              </ul>
            </section>
          </div>

          <div className="grid gap-6 xl:grid-cols-3">
            <section aria-label="Próximos servicios" className={`card min-w-0 p-2 ${d.money ? 'xl:col-span-2' : 'xl:col-span-3'}`}>
              <div className="flex items-center justify-between gap-3 px-4 pt-4 pb-2">
                <h2 className="text-[1.05rem] font-semibold">Próximos servicios</h2>
                <Link to="/panel/servicios" className="text-sm font-semibold text-brand hover:underline">Ver todos</Link>
              </div>
              {next === null && <p className="px-4 pb-4 text-sm text-muted">Cargando…</p>}
              {next?.length === 0 && <p className="px-4 pb-4 text-sm text-muted">No quedan servicios para hoy ni mañana.</p>}
              {next && next.length > 0 && (
                <ul className="divide-y divide-line">
                  {next.map((s) => (
                    <li key={s.id}>
                      <Link to={`/panel/servicios/${s.id}`}
                        className="flex items-center gap-4 rounded-lg px-4 py-3 transition-colors hover:bg-sunken focus-visible:outline-2 focus-visible:outline-brand">
                        <span className="w-14 shrink-0 text-center leading-tight">
                          <span className="block font-semibold tabular-nums">{timeMadrid(s.start)}</span>
                          <span className="block text-xs text-subtle">{SHORT_DAY.format(new Date(s.start))}</span>
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block truncate font-medium">{s.recipientName}</span>
                          <span className="block truncate text-sm text-muted">{s.typeName} · {s.workerName ?? 'Sin trabajador'}</span>
                        </span>
                        <ServiceStatusBadge status={s.status} />
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </section>

            {d.money && (
              <section aria-label="Cobros" className="card flex min-w-0 flex-col p-5 sm:p-6">
                <h2 className="text-[1.05rem] font-semibold">Cobros</h2>
                <div className="mt-4 grid gap-3">
                  <Money to="/panel/cobros" label="Pendiente de cobro" icon={WalletIcon} value={eur(d.money.receivable)} />
                  <Money to="/panel/cobros" label="Vencido (más de 30 días)" icon={AlertCircleIcon} value={eur(d.money.overdueAmount)}
                    detail={d.money.overdueCount > 0 ? `${d.money.overdueCount} cobros` : 'Nada vencido'} highlight={d.money.overdueCount > 0} />
                </div>
              </section>
            )}
          </div>

          <Group title="Este mes, hasta hoy">
            <Tile to="/panel/informes" label="Servicios realizados" icon={CircleCheckIcon} value={d.month.done}
              detail={`${hoursDecimal(d.month.realMinutes)} h trabajadas`} />
            <Tile to="/panel/informes" label="Puntualidad" icon={TimerIcon} value={punctuality === null ? '—' : `${punctuality} %`}
              detail={d.month.withCheckIn > 0 ? `${d.month.punctual} de ${d.month.withCheckIn} entradas a su hora (≤ 10 min)` : 'Sin fichajes todavía'} />
            <Tile to="/panel/informes" label="Cancelados" icon={CircleXIcon} value={d.month.cancelled} />
            {d.money && <Tile to="/panel/informes?vista=economico" label="Ingresos del mes" icon={EuroIcon} value={eur(d.money.incomeMonth)}
              detail="Liquidados o calculados con las tarifas vigentes" />}
          </Group>
        </>
      )}
      <ConnectionStatus />
    </div>
  )
}

const SHORT_DAY = new Intl.DateTimeFormat('es-ES', { weekday: 'short', day: 'numeric', timeZone: 'Europe/Madrid' })

function Group({ title, heading, children }: { title: string; heading?: string; children: ReactNode }) {
  return (
    <section aria-label={title}>
      <h2 className="mb-3 text-[1.05rem] font-semibold first-letter:uppercase">{heading ?? title}</h2>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">{children}</div>
    </section>
  )
}

type IconType = ComponentType<{ className?: string }>

/** Tarjeta-enlace de una cifra. Con {@code highlight}, borde ámbar y la marca «Requiere atención». */
function Tile({ to, label, value, detail, highlight, icon: Icon }: {
  to: string
  label: string
  value: number | string
  detail?: string
  highlight?: boolean
  icon?: IconType
}) {
  return (
    <Link to={to}
      className={`group card flex h-full flex-col p-5 transition-[box-shadow,border-color] duration-200 hover:shadow-raised focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand ${
        highlight ? 'border-warn-line/70 bg-warn-bg' : 'hover:border-line-strong'}`}>
      <span className="flex items-start justify-between gap-3">
        <span className={`text-[1.875rem] leading-9 font-bold tracking-tight tabular-nums ${highlight ? 'text-warn' : ''}`}>{value}</span>
        {Icon && (
          <span aria-hidden="true" className={`rounded-lg p-2 transition-colors ${
            highlight ? 'bg-warn-soft text-warn' : 'bg-sunken text-subtle group-hover:bg-brand-soft group-hover:text-brand'}`}>
            <Icon className="h-5 w-5" />
          </span>
        )}
      </span>
      <span className="mt-2 block font-semibold text-ink">{label}</span>
      {detail && <span className="mt-0.5 block text-sm text-muted">{detail}</span>}
      {highlight && <Attention />}
    </Link>
  )
}

function Attention() {
  return (
    <span className="mt-3 inline-flex items-center gap-1.5 self-start rounded-full bg-warn-soft px-2.5 py-0.5 text-xs font-semibold text-warn">
      <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-warn-line" />
      Requiere atención
    </span>
  )
}

/** Fila de la lista «Por resolver»: icono, qué es, cuántos y una flecha. */
function Task({ to, label, value, detail, highlight, icon: Icon }: {
  to: string
  label: string
  value: number
  detail?: string
  highlight?: boolean
  icon: IconType
}) {
  return (
    <li>
      <Link to={to} className="group flex items-center gap-3 rounded-lg px-4 py-3 transition-colors hover:bg-sunken focus-visible:outline-2 focus-visible:outline-brand">
        <span aria-hidden="true" className={`rounded-lg p-2 ${highlight ? 'bg-warn-soft text-warn' : 'bg-sunken text-subtle'}`}>
          <Icon className="h-5 w-5" />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block font-medium">{label}</span>
          {detail && <span className="block text-sm text-muted">{detail}</span>}
          {highlight && <span className="sr-only"> · Requiere atención</span>}
        </span>
        <span className={`min-w-8 rounded-full px-2 py-0.5 text-center text-sm font-bold tabular-nums ${highlight ? 'bg-warn-soft text-warn' : 'text-muted'}`}>{value}</span>
        <ChevronRightIcon className="h-4 w-4 shrink-0 text-subtle transition-transform group-hover:translate-x-0.5" />
      </Link>
    </li>
  )
}

/** Importe de la tarjeta de cobros. */
function Money({ to, label, value, detail, highlight, icon: Icon }: {
  to: string
  label: string
  value: string
  detail?: string
  highlight?: boolean
  icon: IconType
}) {
  return (
    <Link to={to} className={`flex items-center gap-4 rounded-xl border p-4 transition-colors focus-visible:outline-2 focus-visible:outline-brand ${
      highlight ? 'border-warn-line/70 bg-warn-bg hover:bg-warn-soft/50' : 'border-line hover:bg-sunken'}`}>
      <span className="min-w-0 flex-1">
        <span className={`block text-2xl font-bold tracking-tight tabular-nums ${highlight ? 'text-warn' : ''}`}>{value}</span>
        <span className="block font-medium">{label}</span>
        {detail && <span className="block text-sm text-muted">{detail}</span>}
      </span>
      <span aria-hidden="true" className={`rounded-lg p-2 ${highlight ? 'bg-warn-soft text-warn' : 'bg-sunken text-subtle'}`}><Icon className="h-5 w-5" /></span>
    </Link>
  )
}
