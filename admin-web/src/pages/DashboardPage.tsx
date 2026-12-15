import { useEffect, useState, type ComponentType, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/client'
import { reportsApi, servicesApi } from '../api/records'
import { ROLE_LABEL, type Dashboard } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { addDays, todayMadrid } from '../components/common'
import ConnectionStatus from '../components/ConnectionStatus'
import {
  AlertCircleIcon, AlertTriangleIcon, CalendarClockIcon, CalendarIcon, CalendarOffIcon, CircleCheckIcon, CircleXIcon, ClockIcon,
  EuroIcon, FileTextIcon, RouteIcon, TimerIcon, UserXIcon, WalletIcon,
} from '../components/icons'
import StackedBars, { SERIES_COLORS } from '../components/StackedBars'
import { Alert } from '../components/ui'
import { eur, hoursDecimal } from './billing/format'

const WEEKDAY = new Intl.DateTimeFormat('es-ES', { weekday: 'short', day: 'numeric', timeZone: 'UTC' })
const LONG_DAY = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const utc = (day: string) => new Date(`${day}T00:00:00Z`)

/** Inicio de la oficina: hoy, próximos días, lo que hay que revisar, el mes en curso y la carga de trabajo. */
export default function DashboardPage() {
  const { user, can } = useAuth()
  const office = can('SERVICIOS_GESTIONAR')
  const [d, setD] = useState<Dashboard | null>(null)
  const [conflicts, setConflicts] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!office) return
    let cancelled = false
    reportsApi.dashboard().then((r) => !cancelled && setD(r))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudo cargar el resumen.'))
    servicesApi.conflicts(todayMadrid(), addDays(todayMadrid(), 30))
      .then((c) => !cancelled && setConflicts(c.length)).catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [office])

  const punctuality = d && d.month.withCheckIn > 0 ? Math.round((d.month.punctual / d.month.withCheckIn) * 100) : null
  return (
    <div className="animate-page-in space-y-8">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">Hola, {user?.fullName}</h1>
        <p className="mt-1.5 text-muted">Has entrado como {user && ROLE_LABEL[user.role].toLowerCase()}.</p>
      </div>
      {error && <Alert>{error}</Alert>}
      {office && !d && !error && <p className="text-muted">Cargando el resumen…</p>}
      {d && (
        <>
          <Group title={`Hoy, ${LONG_DAY.format(utc(d.date))}`}>
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}`} label="Servicios" icon={CalendarIcon} value={d.today.total}
              detail={`${d.today.done} realizados · ${d.today.inProgress} en curso`} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=ASIGNADO`} label="Asignados sin fichar" icon={ClockIcon}
              value={d.today.notCheckedIn} detail="Debían haber empezado hace más de 15 min" highlight={d.today.notCheckedIn > 0} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=PENDIENTE`} label="Sin asignar hoy" icon={UserXIcon}
              value={d.today.unassigned} highlight={d.today.unassigned > 0} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=CANCELADO`} label="Cancelados hoy" icon={CircleXIcon} value={d.today.cancelled} />
          </Group>

          <Group title="Por resolver">
            {conflicts !== null && conflicts > 0 && (
              <Tile to="/panel/servicios/conflictos" label="Conflictos de agenda" icon={AlertTriangleIcon} value={conflicts} highlight />
            )}
            <Tile to="/panel/servicios?status=PENDIENTE" label="Sin asignar (7 días)" icon={CalendarClockIcon} value={d.upcoming.unassigned}
              detail={d.upcoming.openOffers > 0 ? `${d.upcoming.openOffers} ofrecidos esperando respuesta` : undefined}
              highlight={d.upcoming.unassigned > 0} />
            <Tile to="/panel/kilometros" label="Km por revisar (30 días)" icon={RouteIcon} value={d.reviews.kmPending} highlight={d.reviews.kmPending > 0} />
            {can('TRABAJADORES_GESTIONAR') && (
              <Tile to="/panel/ausencias" label="Ausencias por decidir" icon={CalendarOffIcon} value={d.reviews.absencesPending}
                highlight={d.reviews.absencesPending > 0} />
            )}
            {can('LIQUIDACIONES_GESTIONAR') && (
              <Tile to="/panel/liquidaciones?status=BORRADOR" label="Liquidaciones en borrador" icon={FileTextIcon} value={d.reviews.settlementsDraft} />
            )}
          </Group>

          <Group title="Este mes, hasta hoy">
            <Tile to="/panel/informes" label="Servicios realizados" icon={CircleCheckIcon} value={d.month.done}
              detail={`${hoursDecimal(d.month.realMinutes)} h trabajadas`} />
            <Tile to="/panel/informes" label="Puntualidad" icon={TimerIcon} value={punctuality === null ? '—' : `${punctuality} %`}
              detail={d.month.withCheckIn > 0 ? `${d.month.punctual} de ${d.month.withCheckIn} entradas a su hora (≤ 10 min)` : 'Sin fichajes todavía'} />
            <Tile to="/panel/informes" label="Cancelados" icon={CircleXIcon} value={d.month.cancelled} />
            {d.money && <Tile to="/panel/informes?vista=economico" label="Ingresos del mes" icon={EuroIcon} value={eur(d.money.incomeMonth)}
              detail="Liquidados o calculados con las tarifas vigentes" />}
          </Group>

          {d.money && (
            <Group title="Cobros">
              <Tile to="/panel/cobros" label="Pendiente de cobro" icon={WalletIcon} value={eur(d.money.receivable)} />
              <Tile to="/panel/cobros" label="Vencido (más de 30 días)" icon={AlertCircleIcon} value={eur(d.money.overdueAmount)}
                detail={d.money.overdueCount > 0 ? `${d.money.overdueCount} cobros` : 'Nada vencido'} highlight={d.money.overdueCount > 0} />
            </Group>
          )}

          <section className="rounded-2xl border border-line bg-white p-5 shadow-card" aria-label="Carga de los próximos 14 días">
            <StackedBars title="Servicios de los próximos 14 días"
              series={[{ name: 'Realizados', color: SERIES_COLORS.done }, { name: 'Asignados', color: SERIES_COLORS.assigned },
                { name: 'Sin asignar', color: SERIES_COLORS.unassigned }]}
              data={d.load.map((l) => ({ label: WEEKDAY.format(utc(l.day)), title: LONG_DAY.format(utc(l.day)),
                values: [l.done, l.assigned, l.unassigned] }))} />
          </section>
        </>
      )}
      <ConnectionStatus />
    </div>
  )
}

function Group({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section aria-label={title}>
      <h2 className="mb-3 text-lg font-semibold tracking-tight first-letter:uppercase">{title}</h2>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">{children}</div>
    </section>
  )
}

/** Tarjeta-enlace de una cifra. Con {@code highlight}, borde y fondo ámbar y una marca «Requiere atención». */
function Tile({ to, label, value, detail, highlight, icon: Icon }: {
  to: string
  label: string
  value: number | string
  detail?: string
  highlight?: boolean
  icon?: ComponentType<{ className?: string }>
}) {
  return (
    <Link to={to}
      className={`group flex flex-col rounded-2xl shadow-sm transition-all duration-200 hover:-translate-y-0.5 hover:shadow-md active:translate-y-0 active:scale-[0.99] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand ${
        highlight ? 'border-2 border-warn-line bg-warn-bg p-[19px]' : 'border border-line bg-white p-5 hover:border-line-strong'}`}>
      <span className="flex items-start justify-between gap-3">
        <span className="text-3xl font-bold tracking-tight tabular-nums">{value}</span>
        {Icon && (
          <span aria-hidden="true" className={`rounded-xl p-2 transition-colors ${
            highlight ? 'bg-warn-soft text-warn' : 'bg-paper text-muted group-hover:bg-brand-soft group-hover:text-brand'}`}>
            <Icon className="h-5 w-5" />
          </span>
        )}
      </span>
      <span className="mt-1 block font-semibold text-ink">{label}</span>
      {detail && <span className="mt-1 block text-sm text-muted">{detail}</span>}
      {highlight && (
        <span className="mt-3 inline-flex items-center gap-1.5 self-start rounded-full bg-warn-soft px-2.5 py-0.5 text-xs font-semibold text-warn">
          <span aria-hidden="true" className="relative flex h-2 w-2">
            <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-warn-line opacity-75" />
            <span className="relative inline-flex h-2 w-2 rounded-full bg-warn-line" />
          </span>
          Requiere atención
        </span>
      )}
    </Link>
  )
}
