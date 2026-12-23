import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { financeApi } from '../../api/records'
import type { FinanceReport } from '../../api/types'
import { dayKeyMadrid, Section, todayMadrid } from '../../components/common'
import { Alert, Button, TextField } from '../../components/ui'
import { day, eur, hoursDecimal } from './format'
import { downloadBlob } from '../reports/shared'

const MONTH = new Intl.DateTimeFormat('es-ES', { month: 'long', year: 'numeric', timeZone: 'UTC' })

function firstOfMonth(today: string): string {
  return `${today.slice(0, 8)}01`
}

function pct(part: number, whole: number): string {
  return whole > 0 ? `${(Math.round((part / whole) * 1000) / 10).toLocaleString('es-ES')} %` : '—'
}

function km(v: number): string {
  return `${v.toLocaleString('es-ES', { maximumFractionDigits: 2 })} km`
}

/** Informe económico: ingresos, km y rentabilidad por mes, por trabajador y por servicio (pestaña de «Informes»). */
export default function FinanceReportPage() {
  const [from, setFrom] = useState(() => firstOfMonth(todayMadrid()))
  const [to, setTo] = useState(() => todayMadrid())
  const [report, setReport] = useState<FinanceReport | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async (f: string, t: string) => {
    setBusy(true)
    setError(null)
    try {
      setReport(await financeApi.report(f, t))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo calcular el informe.')
    } finally {
      setBusy(false)
    }
  }, [])
  useEffect(() => {
    void load(firstOfMonth(todayMadrid()), todayMadrid())
  }, [load])

  const csv = async () => {
    try {
      downloadBlob(await financeApi.reportCsv(from, to), `economico-${from}-${to}.csv`)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo descargar.')
    }
  }

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (from && to) void load(from, to)
  }

  const t = report?.totals
  return (
    <div className="space-y-5">
      <form onSubmit={submit} aria-label="Periodo del informe" className="flex flex-wrap items-end gap-3 print:hidden">
        <TextField label="Desde" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        <TextField label="Hasta" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
        <Button type="submit" disabled={busy}>Ver informe</Button>
        <Button type="button" variant="secondary" onClick={() => void csv()}>Descargar Excel (CSV)</Button>
        <Button type="button" variant="secondary" onClick={() => window.print()}>Imprimir / PDF</Button>
      </form>
      {error && <Alert>{error}</Alert>}
      {busy && !report && <p>Calculando…</p>}
      {report && t && (
        <>
          <p className="text-sm text-muted">
            Servicios realizados del {day(report.from)} al {day(report.to)}. Cada servicio cuenta con su importe liquidado
            o, si aún no lo está, con el cálculo provisional. Los ajustes manuales no se reparten por servicio.
          </p>
          {t.withoutRate > 0 && (
            <Alert tone="info">{t.withoutRate === 1 ? 'Un servicio no tiene' : `${t.withoutRate} servicios no tienen`} tarifa vigente: cuentan como 0 €.</Alert>
          )}
          <Section title="Resumen">
            <dl className="grid grid-cols-2 gap-x-6 gap-y-3 sm:grid-cols-4" aria-label="Resumen del periodo">
              <Kpi label="Ingresos (cobro a clientes)" value={eur(t.income)} detail={`Tiempo ${eur(t.timeIncome)} · km ${eur(t.kmIncome)}`} />
              <Kpi label="Coste (pago a trabajadores)" value={eur(t.cost)} />
              <Kpi label="Rentabilidad" value={eur(t.margin)} detail={pct(t.margin, t.income)} />
              <Kpi label="Servicios" value={String(t.services)} detail={`${hoursDecimal(t.clientMinutes)} h cobradas${t.provisional > 0 ? ` · ${t.provisional} sin liquidar` : ''}`} />
              <Kpi label="Km cobrados a clientes" value={km(t.clientKm)} />
              <Kpi label="Km pagados a trabajadores" value={km(t.workerKm)} />
              <Kpi label="Cobrado en el periodo" value={eur(t.collected)} detail={`Pagado a trabajadores ${eur(t.paidOut)}`} />
              <Kpi label="Pendiente de cobro hoy" value={eur(t.receivable)}
                detail={<Link className="text-brand underline print:no-underline" to="/panel/cobros">Ver cuentas por cobrar</Link>} />
            </dl>
          </Section>

          <Section title="Por mes">
            <Table label="Ingresos por mes" head={['Mes', 'Servicios', 'Horas', 'Ingresos', 'Coste', 'Rentabilidad', 'Km', 'Cobrado']}
              rows={report.months.map((m) => [MONTH.format(new Date(`${m.month}-01T00:00:00Z`)), String(m.services),
                hoursDecimal(m.clientMinutes), eur(m.income), eur(m.cost), `${eur(m.margin)} (${pct(m.margin, m.income)})`,
                km(m.clientKm), eur(m.collected)])} />
          </Section>

          <Section title="Rentabilidad por trabajador">
            {report.workers.length === 0 ? <p className="text-muted">Sin servicios realizados en el periodo.</p> : (
              <Table label="Rentabilidad por trabajador" head={['Trabajador', 'Servicios', 'Horas', 'Ingresos', 'Coste', 'Rentabilidad', 'Km']}
                rows={report.workers.map((w) => [w.workerName, String(w.services), hoursDecimal(w.workerMinutes), eur(w.income),
                  eur(w.cost), `${eur(w.margin)} (${pct(w.margin, w.income)})`, km(w.workerKm)])} />
            )}
          </Section>

          <Section title="Rentabilidad por servicio">
            {report.services.length === 0 ? <p className="text-muted">Sin servicios realizados en el periodo.</p> : (
              <>
                <Table label="Rentabilidad por servicio" text={4} head={['Fecha', 'Servicio', 'Cliente', 'Trabajador', 'Horas', 'Km', 'Ingresos', 'Coste', 'Rentabilidad']}
                  rows={report.services.map((s) => [day(dayKeyMadrid(s.start)),
                    <Link key="l" className="text-brand underline print:no-underline" to={`/panel/servicios/${s.serviceId}`}>{s.typeName} · {s.recipientName}</Link>,
                    s.clientName, s.workerName, hoursDecimal(s.clientMinutes), km(s.clientKm), eur(s.income), eur(s.cost),
                    `${eur(s.margin)}${s.provisional ? ' · provisional' : ''}`])} />
                {report.truncated && <p className="mt-2 text-sm text-muted">Se muestran los 500 primeros servicios; los totales los incluyen todos.</p>}
              </>
            )}
          </Section>
        </>
      )}
    </div>
  )
}

function Kpi({ label, value, detail }: { label: string; value: string; detail?: React.ReactNode }) {
  return (
    <div>
      <dt className="text-sm font-medium text-muted">{label}</dt>
      <dd className="mt-0.5 text-2xl font-bold tracking-tight tabular-nums">{value}</dd>
      {detail && <dd className="text-sm text-muted">{detail}</dd>}
    </div>
  )
}

/** {@code text}: cuántas columnas del principio son texto (alineadas a la izquierda); el resto, cifras. */
function Table({ label, head, rows, text = 1 }: { label: string; head: string[]; rows: React.ReactNode[][]; text?: number }) {
  return (
    <div className="overflow-x-auto">
      <table className="data-table w-full min-w-[40rem] text-sm" aria-label={label}>
        <thead className="text-left text-muted">
          <tr>{head.map((h, i) => <th key={h} className={`py-2 pr-3 font-normal ${i >= text ? 'text-right' : ''}`}>{h}</th>)}</tr>
        </thead>
        <tbody className="divide-y divide-line">
          {rows.map((r, i) => (
            <tr key={i}>{r.map((c, j) => <td key={j} className={`py-2 pr-3 ${j >= text ? 'text-right whitespace-nowrap' : ''}`}>{c}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
