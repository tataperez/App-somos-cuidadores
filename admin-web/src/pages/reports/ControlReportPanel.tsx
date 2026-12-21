import { useEffect, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { clientsApi, controlApi, workersApi } from '../../api/records'
import { SERVICE_CATEGORIES, SERVICE_CATEGORY_LABEL, type ControlFigures, type ControlReport, type ControlRow, type ServiceCategory } from '../../api/types'
import { formatDay, todayMadrid } from '../../components/common'
import { Alert } from '../../components/ui'

const MONTHS = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre']
const EUR = new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' })
const KM = new Intl.NumberFormat('es-ES', { maximumFractionDigits: 1 })
const WHEN = new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })

/** 750 → "12 h 30 min" */
export function hours(minutes: number): string {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return m === 0 ? `${h} h` : h === 0 ? `${m} min` : `${h} h ${m} min`
}

function monthRange(year: number, month: number): { from: string; to: string } {
  const last = new Date(Date.UTC(year, month + 1, 0)).getUTCDate()
  const mm = String(month + 1).padStart(2, '0')
  return { from: `${year}-${mm}-01`, to: `${year}-${mm}-${String(last).padStart(2, '0')}` }
}

function monthLabel(ym: string): string {
  const [y, m] = ym.split('-')
  return `${MONTHS[Number(m) - 1]} ${y}`
}

/**
 * Control de servicios: realizados y cancelados, horas reales y km, con filtros por mes, año, cliente, trabajador y
 * grupo. Lo operativo está separado del dinero (el importe facturable solo lo ve quien gestiona liquidaciones).
 */
export default function ControlReportPanel() {
  const today = todayMadrid()
  const [year, setYear] = useState(Number(today.slice(0, 4)))
  const [month, setMonth] = useState<number | 'all'>(Number(today.slice(5, 7)) - 1)
  const [clientId, setClientId] = useState('')
  const [workerId, setWorkerId] = useState('')
  const [category, setCategory] = useState<ServiceCategory | ''>('')
  const [clients, setClients] = useState<{ id: string; fullName: string }[]>([])
  const [workers, setWorkers] = useState<{ id: string; fullName: string }[]>([])
  const [report, setReport] = useState<ControlReport | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    clientsApi.search({ size: 100 }).then((p) => setClients(p.content)).catch(() => setClients([]))
    workersApi.search({ size: 100 }).then((p) => setWorkers(p.content)).catch(() => setWorkers([]))
  }, [])

  useEffect(() => {
    const range = month === 'all' ? { from: `${year}-01-01`, to: `${year}-12-31` } : monthRange(year, month)
    setReport(null)
    setError(null)
    controlApi.report({ ...range, clientId: clientId || undefined, workerId: workerId || undefined, category })
      .then(setReport)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudo cargar el control.'))
  }, [year, month, clientId, workerId, category])

  const years = Array.from({ length: 5 }, (_, i) => Number(today.slice(0, 4)) - 3 + i)
  const select = 'min-h-11 w-full rounded-lg border border-line-strong bg-white px-3'
  return (
    <div className="space-y-5">
      <form className="grid gap-3 rounded-md border border-ink/10 bg-white p-4 sm:grid-cols-3 lg:grid-cols-5" aria-label="Filtros del control"
        onSubmit={(e) => e.preventDefault()}>
        <label className="grid gap-1 text-sm font-medium">Mes
          <select className={select} value={month} onChange={(e) => setMonth(e.target.value === 'all' ? 'all' : Number(e.target.value))}>
            <option value="all">Todo el año</option>
            {MONTHS.map((m, i) => <option key={m} value={i}>{m}</option>)}
          </select>
        </label>
        <label className="grid gap-1 text-sm font-medium">Año
          <select className={select} value={year} onChange={(e) => setYear(Number(e.target.value))}>
            {years.map((y) => <option key={y} value={y}>{y}</option>)}
          </select>
        </label>
        <label className="grid gap-1 text-sm font-medium">Cliente
          <select className={select} value={clientId} onChange={(e) => setClientId(e.target.value)}>
            <option value="">Todos</option>
            {clients.map((c) => <option key={c.id} value={c.id}>{c.fullName}</option>)}
          </select>
        </label>
        <label className="grid gap-1 text-sm font-medium">Trabajador
          <select className={select} value={workerId} onChange={(e) => setWorkerId(e.target.value)}>
            <option value="">Todos</option>
            {workers.map((w) => <option key={w.id} value={w.id}>{w.fullName}</option>)}
          </select>
        </label>
        <label className="grid gap-1 text-sm font-medium">Tipo de servicio
          <select className={select} value={category} onChange={(e) => setCategory(e.target.value as ServiceCategory | '')}>
            <option value="">Todos</option>
            {SERVICE_CATEGORIES.map((c) => <option key={c} value={c}>{SERVICE_CATEGORY_LABEL[c]}</option>)}
          </select>
        </label>
      </form>
      {error && <Alert>{error}</Alert>}
      {!report && !error && <p>Cargando…</p>}
      {report && <Report r={report} />}
    </div>
  )
}

function Report({ r }: { r: ControlReport }) {
  const money = r.includesMoney
  const t = r.totals
  const head = ['', 'Realizados', 'Cancelados', 'Horas', 'Km', ...(money ? ['Facturable'] : [])]
  const rows = (list: ControlRow[], name: (row: ControlRow) => ReactNode = (row) => row.name) =>
    list.map((row) => [name(row), ...cells(row.figures, money)])
  return (
    <div className="space-y-5">
      <section aria-labelledby="ctl-operativo" className="rounded-md border border-ink/10 bg-white p-4">
        <h2 id="ctl-operativo" className="mb-3 font-medium">Operaciones · del {formatDay(r.from)} al {formatDay(r.to)}</h2>
        <dl className="grid grid-cols-2 gap-4 sm:grid-cols-4">
          <Kpi label="Servicios realizados" value={String(t.done)} />
          <Kpi label="Cancelados" value={String(t.cancelled)} />
          <Kpi label="Horas trabajadas" value={hours(t.minutes)} />
          <Kpi label="Km" value={`${KM.format(t.km)} km`} />
        </dl>
      </section>
      {money && (
        <section aria-labelledby="ctl-dinero" className="rounded-md border border-ink/10 bg-white p-4">
          <h2 id="ctl-dinero" className="mb-3 font-medium">Facturación</h2>
          <dl className="grid grid-cols-2 gap-4">
            <Kpi label="Importe facturable" value={EUR.format(t.billable ?? 0)}
              detail="Según la tarifa aplicable a cada servicio (la liquidada si ya está en una liquidación)" />
            {r.withoutRate > 0 && <Kpi label="Sin tarifa" value={String(r.withoutRate)} detail="Cuentan 0 € hasta crear su tarifa" />}
          </dl>
        </section>
      )}
      <Block title="Por tipo de servicio">
        <Table label="Por grupo de servicio" head={head} rows={rows(r.categories)} />
        {r.types.length > 1 && <Table label="Por tipo" head={head} rows={rows(r.types)} />}
      </Block>
      <Block title="Por cliente"><Table label="Por cliente" head={head} rows={rows(r.clients)} /></Block>
      <Block title="Por trabajador"><Table label="Por trabajador" head={head} rows={rows(r.workers)} /></Block>
      {r.months.length > 1 && (
        <Block title="Histórico mensual">
          <Table label="Histórico mensual" head={head} rows={rows(r.months, (row) => monthLabel(row.key))} />
        </Block>
      )}
      <Houses r={r} />
    </div>
  )
}

function Houses({ r }: { r: ControlReport }) {
  const h = r.houses
  if (h.visits === 0) {
    return <Block title="Servicios de casas"><p className="text-sm text-ink/70">No hay visitas a casas realizadas en este periodo.</p></Block>
  }
  return (
    <Block title="Servicios de casas">
      <dl className="mb-4 grid grid-cols-2 gap-4 sm:grid-cols-4">
        <Kpi label="Casas distintas" value={String(h.houses)} />
        <Kpi label="Visitas" value={String(h.visits)} />
        <Kpi label="Horas" value={hours(h.minutes)} />
        <Kpi label="Km" value={`${KM.format(h.km)} km`} />
      </dl>
      <h3 className="mb-1 text-sm font-medium">Consolidado semanal</h3>
      <Table label="Consolidado semanal" head={['Semana', 'Trabajador', 'Casas', 'Visitas', 'Horas', 'Km']} text={2}
        rows={h.weeks.map((w) => [`Del ${formatDay(w.weekStart)}`, w.workerName, w.houses, w.visits, hours(w.minutes), KM.format(w.km)])} />
      <h3 className="mb-1 mt-4 text-sm font-medium">Por casa</h3>
      <Table label="Horas por casa" head={['Casa', 'Cliente', 'Visitas', 'Horas', 'Trabajadores']} text={2}
        rows={h.byHouse.map((x) => [<span key="c">{x.recipientName}<span className="block text-ink/60">{x.address}</span></span>,
          x.clientName, x.visits, hours(x.minutes), x.workers])} />
      <details className="mt-4">
        <summary className="min-h-11 cursor-pointer py-2 text-sm font-medium text-brand">Historial de visitas ({h.visitList.length}{h.truncated ? '+' : ''})</summary>
        <Table label="Historial de visitas" head={['Fecha', 'Casa', 'Trabajador', 'Horas reales', 'Km']} text={3}
          rows={h.visitList.map((v) => [
            <Link key="l" className="text-brand underline" to={`/panel/servicios/${v.serviceId}`}>{WHEN.format(new Date(v.actualStart))}</Link>,
            v.recipientName, v.workerName, hours(v.minutes), KM.format(v.km)])} />
      </details>
    </Block>
  )
}

function cells(f: ControlFigures, money: boolean): ReactNode[] {
  return [f.done, f.cancelled, hours(f.minutes), KM.format(f.km), ...(money ? [EUR.format(f.billable ?? 0)] : [])]
}

function Block({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="space-y-2 rounded-md border border-ink/10 bg-white p-4" aria-label={title}>
      <h2 className="font-medium">{title}</h2>
      {children}
    </section>
  )
}

function Kpi({ label, value, detail }: { label: string; value: string; detail?: string }) {
  return (
    <div>
      <dt className="text-sm text-ink/60">{label}</dt>
      <dd className="text-lg font-semibold">{value}</dd>
      {detail && <dd className="text-sm text-ink/70">{detail}</dd>}
    </div>
  )
}

/** {@code text}: cuántas columnas del principio son texto; el resto, cifras alineadas a la derecha. */
function Table({ label, head, rows, text = 1 }: { label: string; head: string[]; rows: ReactNode[][]; text?: number }) {
  if (rows.length === 0) return <p className="text-sm text-ink/70">Sin datos.</p>
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[20rem] text-sm" aria-label={label}>
        <thead className="text-left text-ink/60">
          <tr>{head.map((h, i) => <th key={h || i} className={`py-2 pr-3 font-normal ${i >= text ? 'text-right' : ''}`}>{h}</th>)}</tr>
        </thead>
        <tbody className="divide-y divide-ink/10">
          {rows.map((row, i) => (
            <tr key={i}>{row.map((c, j) => <td key={j} className={`py-2 pr-3 ${j >= text ? 'text-right whitespace-nowrap' : ''}`}>{c}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
