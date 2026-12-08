import { useEffect, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/client'
import { reportsApi, servicesApi } from '../api/records'
import { ROLE_LABEL, type Dashboard } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { addDays, todayMadrid } from '../components/common'
import ConnectionStatus from '../components/ConnectionStatus'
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
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Hola, {user?.fullName}</h1>
        <p className="mt-1 text-ink/70">Has entrado como {user && ROLE_LABEL[user.role].toLowerCase()}.</p>
      </div>
      {error && <Alert>{error}</Alert>}
      {office && !d && !error && <p>Cargando el resumen…</p>}
      {d && (
        <>
          <Group title={`Hoy, ${LONG_DAY.format(utc(d.date))}`}>
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}`} label="Servicios" value={d.today.total}
              detail={`${d.today.done} realizados · ${d.today.inProgress} en curso`} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=ASIGNADO`} label="Asignados sin fichar"
              value={d.today.notCheckedIn} detail="Debían haber empezado hace más de 15 min" highlight={d.today.notCheckedIn > 0} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=PENDIENTE`} label="Sin asignar hoy"
              value={d.today.unassigned} highlight={d.today.unassigned > 0} />
            <Tile to={`/panel/servicios?from=${d.date}&to=${d.date}&status=CANCELADO`} label="Cancelados hoy" value={d.today.cancelled} />
          </Group>

          <Group title="Por resolver">
            {conflicts !== null && conflicts > 0 && (
              <Tile to="/panel/servicios/conflictos" label="Conflictos de agenda" value={conflicts} highlight />
            )}
            <Tile to="/panel/servicios?status=PENDIENTE" label="Sin asignar (7 días)" value={d.upcoming.unassigned}
              detail={d.upcoming.openOffers > 0 ? `${d.upcoming.openOffers} ofrecidos esperando respuesta` : undefined}
              highlight={d.upcoming.unassigned > 0} />
            <Tile to="/panel/kilometros" label="Km por revisar (30 días)" value={d.reviews.kmPending} highlight={d.reviews.kmPending > 0} />
            {can('TRABAJADORES_GESTIONAR') && (
              <Tile to="/panel/ausencias" label="Ausencias por decidir" value={d.reviews.absencesPending}
                highlight={d.reviews.absencesPending > 0} />
            )}
            {can('LIQUIDACIONES_GESTIONAR') && (
              <Tile to="/panel/liquidaciones?status=BORRADOR" label="Liquidaciones en borrador" value={d.reviews.settlementsDraft} />
            )}
          </Group>

          <Group title="Este mes, hasta hoy">
            <Tile to="/panel/informes" label="Servicios realizados" value={d.month.done}
              detail={`${hoursDecimal(d.month.realMinutes)} h trabajadas`} />
            <Tile to="/panel/informes" label="Puntualidad" value={punctuality === null ? '—' : `${punctuality} %`}
              detail={d.month.withCheckIn > 0 ? `${d.month.punctual} de ${d.month.withCheckIn} entradas a su hora (≤ 10 min)` : 'Sin fichajes todavía'} />
            <Tile to="/panel/informes" label="Cancelados" value={d.month.cancelled} />
            {d.money && <Tile to="/panel/informes?vista=economico" label="Ingresos del mes" value={eur(d.money.incomeMonth)}
              detail="Liquidados o calculados con las tarifas vigentes" />}
          </Group>

          {d.money && (
            <Group title="Cobros">
              <Tile to="/panel/cobros" label="Pendiente de cobro" value={eur(d.money.receivable)} />
              <Tile to="/panel/cobros" label="Vencido (más de 30 días)" value={eur(d.money.overdueAmount)}
                detail={d.money.overdueCount > 0 ? `${d.money.overdueCount} cobros` : 'Nada vencido'} highlight={d.money.overdueCount > 0} />
            </Group>
          )}

          <section className="rounded-md border border-ink/10 bg-white p-4" aria-label="Carga de los próximos 14 días">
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
      <h2 className="mb-2 text-lg font-medium first-letter:uppercase">{title}</h2>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">{children}</div>
    </section>
  )
}

function Tile({ to, label, value, detail, highlight }: {
  to: string
  label: string
  value: number | string
  detail?: string
  highlight?: boolean
}) {
  return (
    <Link to={to} className={`block rounded-md border bg-white p-4 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand ${highlight ? 'border-amber-400' : 'border-ink/10'}`}>
      <span className="block text-3xl font-semibold">{value}</span>
      <span className="block text-ink/70">{label}</span>
      {detail && <span className="mt-1 block text-sm text-ink/60">{detail}</span>}
    </Link>
  )
}
