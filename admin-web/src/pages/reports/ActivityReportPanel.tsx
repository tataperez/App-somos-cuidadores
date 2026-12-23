import { useCallback, useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { reportsApi } from '../../api/records'
import type { ActivityReport } from '../../api/types'
import { Section, todayMadrid } from '../../components/common'
import StackedBars, { SERIES_COLORS } from '../../components/StackedBars'
import { Alert, Button, TextField } from '../../components/ui'
import { day, hoursDecimal } from '../billing/format'
import { downloadBlob, firstOfMonth } from './shared'

const SHORT = new Intl.DateTimeFormat('es-ES', { day: 'numeric', month: 'short', timeZone: 'UTC' })
const LONG = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const utc = (d: string) => new Date(`${d}T00:00:00Z`)

function pct(part: number, whole: number): string {
  return whole > 0 ? `${Math.round((part / whole) * 100)} %` : '—'
}

/** Informe de actividad: servicios, horas, puntualidad y propuestas, por día, trabajador, tipo y cliente. */
export default function ActivityReportPanel() {
  const [from, setFrom] = useState(() => firstOfMonth(todayMadrid()))
  const [to, setTo] = useState(() => todayMadrid())
  const [report, setReport] = useState<ActivityReport | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async (f: string, t: string) => {
    setBusy(true)
    setError(null)
    try {
      setReport(await reportsApi.activity(f, t))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo calcular el informe.')
    } finally {
      setBusy(false)
    }
  }, [])
  useEffect(() => {
    void load(firstOfMonth(todayMadrid()), todayMadrid())
  }, [load])

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (from && to) void load(from, to)
  }
  const csv = async () => {
    try {
      downloadBlob(await reportsApi.activityCsv(from, to), `actividad-${from}-${to}.csv`)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo descargar.')
    }
  }

  const t = report?.totals
  return (
    <div className="space-y-5">
      <form onSubmit={submit} aria-label="Periodo del informe de actividad" className="flex flex-wrap items-end gap-3 print:hidden">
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
          <p className="text-sm text-muted">Servicios con inicio entre el {day(report.from)} y el {day(report.to)}.</p>
          <Section title="Resumen">
            <dl className="grid grid-cols-2 gap-x-6 gap-y-3 sm:grid-cols-4" aria-label="Resumen de actividad">
              <Kpi label="Servicios programados" value={String(t.scheduled)} detail={`${t.done} realizados · ${t.pending} por realizar`} />
              <Kpi label="Cancelados" value={String(t.cancelled)} detail={`${pct(t.cancelled, t.scheduled + t.cancelled)} de los servicios`} />
              <Kpi label="Horas trabajadas" value={`${hoursDecimal(t.realMinutes)} h`}
                detail={`Previstas ${hoursDecimal(t.plannedMinutes)} h (${t.realMinutes - t.plannedMinutes >= 0 ? '+' : '−'}${hoursDecimal(Math.abs(t.realMinutes - t.plannedMinutes))} h)`} />
              <Kpi label="Puntualidad" value={pct(t.punctual, t.withCheckIn)}
                detail={t.withCheckIn > 0 ? `${t.punctual} de ${t.withCheckIn} entradas ≤ 10 min · retraso medio ${t.avgDelayMinutes ?? 0} min` : 'Sin fichajes'} />
              <Kpi label="Horas registradas por la oficina" value={String(t.officeRecorded)} detail="Servicios sin fichaje del trabajador" />
              <Kpi label="Propuestas aceptadas" value={String(t.offersAccepted)}
                detail={t.avgAcceptMinutes != null ? `Se aceptan en ${t.avgAcceptMinutes} min de media` : undefined} />
              <Kpi label="Propuestas rechazadas" value={String(t.offersRejected)} />
            </dl>
          </Section>

          {report.days.length > 1 && (
            <Section title="Por día">
              <StackedBars title="Servicios por día"
                series={[{ name: 'Realizados', color: SERIES_COLORS.done }, { name: 'Por realizar', color: SERIES_COLORS.assigned }]}
                data={report.days.map((d) => ({ label: SHORT.format(utc(d.day)), title: LONG.format(utc(d.day)),
                  values: [d.done, d.scheduled - d.done] }))} />
            </Section>
          )}

          <Section title="Por trabajador">
            {report.workers.length === 0 ? <p className="text-muted">Sin servicios realizados ni propuestas en el periodo.</p> : (
              <Table label="Actividad por trabajador" text={1}
                head={['Trabajador', 'Realizados', 'Horas', 'Puntualidad', 'Retraso medio', 'Aceptadas', 'Rechazadas']}
                rows={report.workers.map((w) => [w.workerName, String(w.done), hoursDecimal(w.realMinutes),
                  w.withCheckIn > 0 ? `${pct(w.punctual, w.withCheckIn)} (${w.punctual}/${w.withCheckIn})` : '—',
                  w.avgDelayMinutes != null ? `${w.avgDelayMinutes} min` : '—', String(w.offersAccepted), String(w.offersRejected)])} />
            )}
          </Section>

          <div className="grid gap-5 lg:grid-cols-2">
            <Section title="Por tipo de servicio">
              {report.types.length === 0 ? <p className="text-muted">Sin datos.</p> : (
                <Table label="Actividad por tipo" text={1} head={['Tipo', 'Realizados', 'Horas', 'Cancelados']}
                  rows={report.types.map((ty) => [ty.typeName, String(ty.done), hoursDecimal(ty.realMinutes), String(ty.cancelled)])} />
              )}
            </Section>
            <Section title="Motivos de cancelación">
              {report.cancelReasons.length === 0 ? <p className="text-muted">Ninguna cancelación.</p> : (
                <Table label="Motivos de cancelación" text={1} head={['Motivo', 'Servicios']}
                  rows={report.cancelReasons.map((m) => [m.reason, String(m.count)])} />
              )}
            </Section>
          </div>

          <Section title="Por cliente">
            {report.clients.length === 0 ? <p className="text-muted">Sin datos.</p> : (
              <Table label="Actividad por cliente" text={1} head={['Cliente', 'Realizados', 'Horas', 'Cancelados']}
                rows={report.clients.map((c) => [
                  <Link key="c" className="text-brand underline print:no-underline" to={`/panel/clientes/${c.clientId}`}>{c.clientName}</Link>,
                  String(c.done), hoursDecimal(c.realMinutes), String(c.cancelled)])} />
            )}
          </Section>
        </>
      )}
    </div>
  )
}

function Kpi({ label, value, detail }: { label: string; value: string; detail?: string }) {
  return (
    <div>
      <dt className="text-sm font-medium text-muted">{label}</dt>
      <dd className="mt-0.5 text-2xl font-bold tracking-tight tabular-nums">{value}</dd>
      {detail && <dd className="text-sm text-muted">{detail}</dd>}
    </div>
  )
}

/** {@code text}: cuántas columnas del principio son texto; el resto, cifras alineadas a la derecha. */
function Table({ label, head, rows, text }: { label: string; head: string[]; rows: ReactNode[][]; text: number }) {
  return (
    <div className="overflow-x-auto">
      <table className="data-table w-full min-w-[20rem] text-sm" aria-label={label}>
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
