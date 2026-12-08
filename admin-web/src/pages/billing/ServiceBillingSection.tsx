import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { financeApi } from '../../api/records'
import { SETTLEMENT_STATUS_LABEL, type PartyBilling, type ServiceBilling } from '../../api/types'
import { Section } from '../../components/common'
import { Alert } from '../../components/ui'
import { eur, hoursMinutes, timeBreakdown } from './format'

/**
 * Detalle del cálculo del servicio: lo que se cobra al cliente y lo que se paga al trabajador, por separado,
 * y la rentabilidad. Solo para quien gestiona liquidaciones. {@code refreshKey} cambia al registrar horas o km.
 */
export default function ServiceBillingSection({ serviceId, refreshKey }: { serviceId: string; refreshKey: string }) {
  const [billing, setBilling] = useState<ServiceBilling | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    financeApi.service(serviceId)
      .then((b) => !cancelled && setBilling(b))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudo calcular la facturación.'))
    return () => {
      cancelled = true
    }
  }, [serviceId, refreshKey])

  if (error) return <Section title="Facturación"><Alert>{error}</Alert></Section>
  if (!billing || !billing.completed || !billing.client || !billing.worker) return null
  const marginPct = billing.margin != null && billing.client.line.total > 0
    ? Math.round((billing.margin / billing.client.line.total) * 1000) / 10 : null

  return (
    <Section title="Facturación">
      <div className="grid gap-4 sm:grid-cols-2">
        <PartyCard title="Cobro al cliente" p={billing.client} />
        <PartyCard title="Pago al trabajador" p={billing.worker} />
      </div>
      {billing.margin != null && (
        <p className="mt-3" aria-label="Rentabilidad del servicio">
          Rentabilidad del servicio: <span className="font-semibold">{eur(billing.margin)}</span>
          {marginPct != null && ` (${marginPct.toLocaleString('es-ES')} % de lo cobrado)`}
        </p>
      )}
    </Section>
  )
}

function PartyCard({ title, p }: { title: string; p: PartyBilling }) {
  const l = p.line
  return (
    <div className="rounded-md border border-ink/10 p-3" role="group" aria-label={title}>
      <h3 className="font-medium">{title}</h3>
      <p className="text-sm text-ink/70">
        {p.settled && p.settlementId
          ? <>En <Link className="text-brand underline" to={`/panel/liquidaciones/${p.settlementId}`}>liquidación</Link>{p.settlementStatus && ` (${SETTLEMENT_STATUS_LABEL[p.settlementStatus].toLowerCase()})`}: cifras guardadas con la tarifa aplicada.</>
          : 'Provisional: aún no liquidado, con las tarifas vigentes.'}
      </p>
      <dl className="mt-2 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
        <dt className="text-ink/60">Duración</dt><dd>{hoursMinutes(l.minutes)}</dd>
        <dt className="text-ink/60">Tarifa aplicada</dt><dd>{timeBreakdown(l)}</dd>
        <dt className="text-ink/60">Coste del tiempo</dt><dd>{eur(l.timeAmount)}</dd>
        <dt className="text-ink/60">Kilómetros</dt><dd>{l.km.toLocaleString('es-ES')} km{l.perKmAmount != null && ` × ${eur(l.perKmAmount)}`}</dd>
        <dt className="text-ink/60">Coste del desplazamiento</dt><dd>{eur(l.kmAmount)}</dd>
        <dt className="font-medium">Total</dt><dd className="font-semibold">{eur(l.total)}</dd>
      </dl>
      {l.issues.map((i) => <p key={i} className="mt-1 text-sm text-amber-900">⚠ {i}</p>)}
    </div>
  )
}
