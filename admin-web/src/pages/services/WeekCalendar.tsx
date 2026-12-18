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
            className={`min-h-24 rounded-md border bg-white p-2 ${day === today ? 'border-brand' : 'border-ink/10'}`}>
            <h3 className={`mb-2 text-sm font-medium ${day === today ? 'text-brand' : 'text-ink/80'}`}>{label}</h3>
            {items.length === 0 && <p className="text-xs text-ink/50">—</p>}
            <ul className="space-y-1.5">
              {items.map((s) => (
                <li key={s.id}>
                  <Link to={`/panel/servicios/${s.id}`}
                    className={`block rounded px-2 py-1 text-xs hover:opacity-80 focus-visible:outline-2 focus-visible:outline-brand ${STATUS_STYLE[s.status]}`}>
                    <span className="block font-medium">{s.endOpen ? `${timeMadrid(s.start)} · fin abierto` : `${timeMadrid(s.start)}–${timeMadrid(s.end)}`}</span>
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
