import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { settlementsApi } from '../../api/records'
import type { Party, Receivable } from '../../api/types'
import { dayKeyMadrid } from '../../components/common'
import { Alert } from '../../components/ui'
import { day, eur } from './format'

const DAY_MS = 86_400_000

/** Cuentas por cobrar (clientes) y pagos pendientes a trabajadores: lo aprobado que aún no está pagado del todo. */
export default function ReceivablesPage() {
  const [party, setParty] = useState<Party>('CLIENTE')
  const [items, setItems] = useState<Receivable[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setItems(null)
    setError(null)
    settlementsApi.receivables(party).then(setItems)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los pendientes.'))
  }, [party])

  const total = (items ?? []).reduce((sum, r) => sum + r.outstanding, 0)
  const client = party === 'CLIENTE'
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">{client ? 'Cuentas por cobrar' : 'Pagos pendientes a trabajadores'}</h1>
        <div className="flex gap-1 rounded-md border border-ink/20 p-1" role="group" aria-label="Ver">
          {(['CLIENTE', 'TRABAJADOR'] as Party[]).map((p) => (
            <button key={p} type="button" aria-pressed={party === p} onClick={() => setParty(p)}
              className={`min-h-11 rounded px-3 ${party === p ? 'bg-brand text-white' : 'hover:bg-ink/5'}`}>
              {p === 'CLIENTE' ? 'Por cobrar' : 'Por pagar'}
            </button>
          ))}
        </div>
      </div>
      <p className="text-sm text-ink/70">
        {client ? 'Cobros a clientes aprobados que aún no están cobrados del todo.' : 'Liquidaciones aprobadas que aún no están pagadas del todo.'}
        {' '}Para registrar un {client ? 'cobro' : 'pago'}, abre la liquidación.
      </p>
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && <p className="text-ink/70">No hay importes pendientes.</p>}
      {items && items.length > 0 && (
        <>
          <p className="text-xl font-semibold" aria-label="Total pendiente">Total pendiente: {eur(total)}</p>
          <div className="overflow-x-auto">
            <table className="w-full min-w-[36rem] text-sm" aria-label={client ? 'Cuentas por cobrar' : 'Pagos pendientes'}>
              <thead className="text-left text-ink/60">
                <tr>
                  <th className="py-2 pr-3 font-normal">{client ? 'Cliente' : 'Trabajador'}</th>
                  <th className="py-2 pr-3 font-normal">Periodo</th>
                  <th className="py-2 pr-3 text-right font-normal">Total</th>
                  <th className="py-2 pr-3 text-right font-normal">{client ? 'Cobrado' : 'Pagado'}</th>
                  <th className="py-2 pr-3 text-right font-normal">Pendiente</th>
                  <th className="py-2 text-right font-normal">Días desde la aprobación</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-ink/10">
                {items.map((r) => (
                  <tr key={r.settlementId}>
                    <td className="py-2 pr-3">
                      <Link className="text-brand underline" to={`/panel/liquidaciones/${r.settlementId}`}>{r.partyName}</Link>
                    </td>
                    <td className="py-2 pr-3 whitespace-nowrap">{day(r.periodFrom)} – {day(r.periodTo)}</td>
                    <td className="py-2 pr-3 text-right">{eur(r.total)}</td>
                    <td className="py-2 pr-3 text-right">{eur(r.paid)}</td>
                    <td className="py-2 pr-3 text-right font-medium">{eur(r.outstanding)}</td>
                    <td className="py-2 text-right">{daysSince(r.approvedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  )
}

function daysSince(iso: string): number {
  const approved = new Date(`${dayKeyMadrid(iso)}T00:00:00Z`).getTime()
  const today = new Date(`${dayKeyMadrid(new Date().toISOString())}T00:00:00Z`).getTime()
  return Math.max(0, Math.round((today - approved) / DAY_MS))
}
