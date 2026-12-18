import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import { settlementsApi, type WorkerTotals } from '../../api/records'
import {
  SETTLEMENT_KIND_LABEL, SETTLEMENT_STATUS_LABEL, type Party, type SettlementStatus, type SettlementSummary,
} from '../../api/types'
import { todayMadrid } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'
import { day, eur } from './format'
import PartySelect from './PartySelect'

export const SETTLEMENT_STATUS_STYLE: Record<SettlementStatus, string> = {
  BORRADOR: 'bg-amber-100 text-amber-900',
  APROBADA: 'bg-sky-100 text-sky-900',
  PAGADA: 'bg-emerald-100 text-emerald-900',
  ANULADA: 'bg-ink/10 text-ink/60 line-through',
}

export function SettlementStatusBadge({ status }: { status: SettlementStatus }) {
  return <span className={`rounded px-2 py-0.5 text-sm ${SETTLEMENT_STATUS_STYLE[status]}`}>{SETTLEMENT_STATUS_LABEL[status]}</span>
}

/** Liquidaciones de trabajadores y cobros a clientes. Cálculo interno: no son nóminas ni facturas. */
export default function SettlementsPage() {
  const [params, setParams] = useSearchParams()
  const party = (params.get('party') ?? '') as Party | ''
  const status = (params.get('status') ?? '') as SettlementStatus | ''
  const partyId = params.get('worker') ?? ''
  const [items, setItems] = useState<SettlementSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  const set = (patch: Record<string, string>) => {
    const next = new URLSearchParams(params)
    Object.entries(patch).forEach(([k, v]) => (v ? next.set(k, v) : next.delete(k)))
    setParams(next, { replace: true })
  }

  useEffect(() => {
    let cancelled = false
    settlementsApi.search({ party: partyId ? 'TRABAJADOR' : party, status, partyId: partyId || undefined })
      .then((r) => !cancelled && setItems(r))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudieron cargar.'))
    return () => {
      cancelled = true
    }
  }, [party, status, partyId])

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Liquidaciones y cobros</h1>
        {!creating && <Button onClick={() => setCreating(true)}>Nueva liquidación</Button>}
      </div>
      <p className="text-sm text-ink/70">
        Cálculo interno para revisar y pagar o cobrar: no es una nómina ni una factura legal.
      </p>
      {creating && <CreateForm onCancel={() => setCreating(false)} />}
      <WorkerTotalsPanel />
      <h2 className="text-lg font-semibold">Liquidaciones</h2>
      <div className="grid gap-3 sm:grid-cols-3">
        <SelectField label="Tipo" value={party} onChange={(e) => set({ party: e.target.value })}>
          <option value="">Todos</option>
          <option value="TRABAJADOR">{SETTLEMENT_KIND_LABEL.TRABAJADOR}</option>
          <option value="CLIENTE">{SETTLEMENT_KIND_LABEL.CLIENTE}</option>
        </SelectField>
        <SelectField label="Estado" value={status} onChange={(e) => set({ status: e.target.value })}>
          <option value="">Todos</option>
          {(Object.keys(SETTLEMENT_STATUS_LABEL) as SettlementStatus[]).map((s) => (
            <option key={s} value={s}>{SETTLEMENT_STATUS_LABEL[s]}</option>
          ))}
        </SelectField>
        <PartySelect party="TRABAJADOR" value={partyId} emptyLabel="Todos los trabajadores"
          onChange={(id) => set({ worker: id, ...(id ? { party: 'TRABAJADOR' } : {}) })} />
      </div>
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && <p className="text-ink/70">No hay liquidaciones.</p>}
      {items && items.length > 0 && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Liquidaciones">
          {items.map((s) => (
            <li key={s.id}>
              <Link to={`/panel/liquidaciones/${s.id}`} className="flex flex-wrap items-center justify-between gap-3 p-3 hover:bg-ink/5">
                <span className="min-w-0">
                  <span className="block font-medium">{s.partyName}</span>
                  <span className="block text-sm text-ink/70">
                    {SETTLEMENT_KIND_LABEL[s.party]} · {day(s.periodFrom)}–{day(s.periodTo)} · {s.lines} servicios
                    {s.linesWithIssues > 0 && <span className="text-amber-900"> · {s.linesWithIssues} con incidencias</span>}
                  </span>
                </span>
                <span className="flex items-center gap-3">
                  <span className="font-medium">{eur(s.total)}</span>
                  <SettlementStatusBadge status={s.status} />
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function CreateForm({ onCancel }: { onCancel: () => void }) {
  const navigate = useNavigate()
  const today = todayMadrid()
  const [party, setParty] = useState<Party>('TRABAJADOR')
  const [partyId, setPartyId] = useState('')
  const [from, setFrom] = useState(`${today.slice(0, 7)}-01`)
  const [to, setTo] = useState(today)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)


  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!partyId) {
      setError(party === 'CLIENTE' ? 'Elige el cliente.' : 'Elige el trabajador.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const s = await settlementsApi.create(party, partyId, from, to)
      navigate(`/panel/liquidaciones/${s.id}`)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo crear.')
      setBusy(false)
    }
  }

  return (
    <form onSubmit={(e) => void submit(e)} aria-label="Nueva liquidación"
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-4 sm:grid-cols-2">
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <SelectField label="Tipo" value={party} onChange={(e) => { setParty(e.target.value as Party); setPartyId('') }}>
        <option value="TRABAJADOR">{SETTLEMENT_KIND_LABEL.TRABAJADOR}</option>
        <option value="CLIENTE">{SETTLEMENT_KIND_LABEL.CLIENTE}</option>
      </SelectField>
      <PartySelect key={party} party={party} value={partyId} onChange={setPartyId} emptyLabel="Elige…" />
      <TextField label="Desde" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
      <TextField label="Hasta" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
      <p className="text-sm text-ink/70 sm:col-span-2">
        Incluye los servicios realizados del periodo que aún no estén en otra liquidación del mismo tipo.
      </p>
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>Calcular borrador</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

/** Por trabajador en un periodo: lo liquidado (confirmado), lo pagado, lo pendiente de pagar y los borradores. */
function WorkerTotalsPanel() {
  const today = todayMadrid()
  const [from, setFrom] = useState(`${today.slice(0, 7)}-01`)
  const [to, setTo] = useState(today)
  const [rows, setRows] = useState<WorkerTotals[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    setError(null)
    if (!from || !to) return
    settlementsApi.workerTotals(from, to)
      .then((r) => !cancelled && setRows(r))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los totales.'))
    return () => {
      cancelled = true
    }
  }, [from, to])

  const sum = (f: (r: WorkerTotals) => number) => (rows ?? []).reduce((s, r) => s + f(r), 0)

  return (
    <section aria-label="Pagos a trabajadores" className="space-y-2 rounded-md border border-ink/10 bg-white p-4">
      <h2 className="text-lg font-semibold">Pagos a trabajadores</h2>
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Desde" type="date" value={from} onChange={(e) => e.target.value && setFrom(e.target.value)} />
        <TextField label="Hasta" type="date" value={to} onChange={(e) => e.target.value && setTo(e.target.value)} />
      </div>
      {error && <Alert>{error}</Alert>}
      {rows && rows.length === 0 && <p className="text-sm text-ink/70">No hay liquidaciones de trabajadores en estas fechas.</p>}
      {rows && rows.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[40rem] text-sm">
            <thead className="text-left text-ink/70">
              <tr>
                <th className="py-2 pr-3 font-normal">Trabajador</th>
                <th className="py-2 pr-3 text-right font-normal">Liquidado</th>
                <th className="py-2 pr-3 text-right font-normal">Pagado</th>
                <th className="py-2 pr-3 text-right font-normal">Pendiente de pagar</th>
                <th className="py-2 pr-3 text-right font-normal">Por confirmar</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-ink/10">
              {rows.map((r) => (
                <tr key={r.workerId}>
                  <td className="py-2 pr-3">{r.workerName}</td>
                  <td className="py-2 pr-3 text-right">{eur(r.settled)}</td>
                  <td className="py-2 pr-3 text-right">{eur(r.paid)}</td>
                  <td className={`py-2 pr-3 text-right ${r.outstanding > 0 ? 'font-medium text-amber-900' : ''}`}>{eur(r.outstanding)}</td>
                  <td className="py-2 pr-3 text-right">{r.drafts > 0 ? `${eur(r.draftTotal)} (${r.drafts})` : '—'}</td>
                </tr>
              ))}
            </tbody>
            <tfoot className="font-medium">
              <tr>
                <td className="py-2 pr-3">Total</td>
                <td className="py-2 pr-3 text-right">{eur(sum((r) => r.settled))}</td>
                <td className="py-2 pr-3 text-right">{eur(sum((r) => r.paid))}</td>
                <td className="py-2 pr-3 text-right">{eur(sum((r) => r.outstanding))}</td>
                <td className="py-2 pr-3 text-right">{eur(sum((r) => r.draftTotal))}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      )}
      <p className="text-xs text-ink/60">«Liquidado» son las liquidaciones confirmadas; confirmar no es pagar. El historial de pagos está en cada liquidación.</p>
    </section>
  )
}
