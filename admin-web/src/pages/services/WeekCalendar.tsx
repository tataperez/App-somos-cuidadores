import { Link } from 'react-router'
import type { ServiceSummary } from '../../api/types'
import { addDays, dayKeyMadrid, dayLabelMadrid, timeMadrid, todayMadrid } from '../../components/common'
import { STATUS_STYLE } from './ServicesPage'

/** Lunes (yyyy-mm-dd) de la semana que contiene el día dado. */
export function mondayOf(isoDay: string): string {
  const [y, m, d] = isoDay.split('-').map(Number)
  const weekday = new Date(Date.UTC(y, m - 1, d)).getUTCDay() // 0 = domingo
  return addDays(isoDay, weekday === 0 ? -6 : 1 - weekday)
}

/** Semana de lunes a domingo: columnas en pantallas grandes, días apilados en el móvil. */
export default function WeekCalendar({ monday, services }: { monday: string; services: ServiceSummary[] }) {
  const days = Array.from({ length: 7 }, (_, i) => addDays(monday, i))
  const today = todayMadrid()
  return (
    <div className="grid gap-2 lg:grid-cols-7" aria-label="Calendario semanal">
      {days.map((day) => {
        const items = services.filter((s) => dayKeyMadrid(s.start) === day)
        const label = dayLabelMadrid(`${day}T12:00:00Z`)
        return (
          <section key={day} aria-label={label}
            className={`card min-h-28 p-2.5 ${day === today ? 'ring-2 ring-brand/70' : ''}`}>
            <h3 className={`mb-2 flex items-center justify-between gap-2 px-0.5 text-sm font-semibold ${day === today ? 'text-brand' : 'text-ink'}`}>
              {label}
              {items.length > 0 && <span className="rounded-full bg-sunken px-1.5 text-xs font-semibold text-subtle tabular-nums">{items.length}</span>}
            </h3>
            {items.length === 0 && <p className="px-0.5 text-xs text-subtle">—</p>}
            <ul className="space-y-1.5">
              {items.map((s) => (
                <li key={s.id}>
                  <Link to={`/panel/servicios/${s.id}`}
                    className={`block rounded-md px-2 py-1.5 text-xs transition-opacity hover:opacity-80 focus-visible:outline-2 focus-visible:outline-brand ${STATUS_STYLE[s.status]}`}>
                    <span className="block font-semibold tabular-nums">{s.endOpen ? `${timeMadrid(s.start)} · fin abierto` : `${timeMadrid(s.start)}–${timeMadrid(s.end)}`}</span>
                    <span className="block truncate">{s.recipientName}</span>
                    <span className="block truncate opacity-80">{s.workerName ?? (s.status === 'OFERTADO' ? 'Disponible' : 'Sin asignar')}</span>
                  </Link>
                </li>
              ))}
            </ul>
          </section>
        )
      })}
    </div>
  )
}
