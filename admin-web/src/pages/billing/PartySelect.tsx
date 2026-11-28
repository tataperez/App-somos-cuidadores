import { useEffect, useState } from 'react'
import { clientsApi, workersApi } from '../../api/records'
import type { Party } from '../../api/types'
import { SelectField, TextField } from '../../components/ui'

/** Elegir cliente o trabajador buscando por nombre (la API devuelve como mucho 100 resultados). */
export default function PartySelect({ party, value, onChange, emptyLabel, error }: {
  party: Party
  value: string
  onChange: (id: string) => void
  emptyLabel: string
  error?: string
}) {
  const [q, setQ] = useState('')
  const [people, setPeople] = useState<{ id: string; fullName: string }[]>([])

  useEffect(() => {
    let cancelled = false
    const t = window.setTimeout(() => {
      const search = party === 'CLIENTE' ? clientsApi.search({ q, size: 100 }) : workersApi.search({ q, size: 100 })
      search.then((p) => !cancelled && setPeople(p.content)).catch(() => !cancelled && setPeople([]))
    }, 250)
    return () => {
      cancelled = true
      window.clearTimeout(t)
    }
  }, [party, q])

  const label = party === 'CLIENTE' ? 'Cliente' : 'Trabajador'
  return (
    <div className="grid gap-2">
      <TextField label={`Buscar ${label.toLowerCase()}`} type="search" value={q} onChange={(e) => setQ(e.target.value)} />
      <SelectField label={label} value={value} error={error} onChange={(e) => onChange(e.target.value)}>
        <option value="">{emptyLabel}</option>
        {people.map((p) => <option key={p.id} value={p.id}>{p.fullName}</option>)}
      </SelectField>
    </div>
  )
}
