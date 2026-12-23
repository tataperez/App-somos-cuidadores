import { useEffect, useRef, useState } from 'react'

/**
 * Barras (apiladas si hay varias series) en SVG, sin librerías. Reglas de la guía de visualización:
 * colores categóricos validados en orden fijo (no se reciclan), 2 px de separación entre segmentos, extremo
 * redondeado de 4 px, cuadrícula discreta, leyenda siempre que haya ≥ 2 series, valores al pasar el cursor o con
 * el foco, y la misma información en una tabla (los colores claros no llegan a 3:1 de contraste).
 */
export const SERIES_COLORS = {
  /** Realizados */
  done: '#00b894',
  /** Asignados */
  assigned: '#257de0',
  /** Sin asignar */
  unassigned: '#f47230',
} as const

export interface Series {
  name: string
  color: string
}

export interface BarDatum {
  /** Etiqueta corta del eje (p. ej. «lu 14») */
  label: string
  /** Texto completo para la ayuda y la tabla (p. ej. «lunes, 14 de junio») */
  title: string
  values: number[]
}

const H = 160
const BAR_GAP = 6
const SEG_GAP = 2
const LEFT = 30          // espacio para los números del eje
const MIN_SLOT = 22      // ancho mínimo por barra; si no cabe, el gráfico se desplaza en horizontal
const MAX_BAR = 44       // con pocos días las barras no se hacen enormes
const LABEL_SPACE = 56   // separación mínima entre etiquetas del eje (se saltan las que no caben)

export default function StackedBars({ title, series, data, unit = '' }: {
  title: string
  series: Series[]
  data: BarDatum[]
  unit?: string
}) {
  const [hover, setHover] = useState<number | null>(null)
  // Se dibuja al tamaño real del contenedor: el texto mantiene su tamaño en móvil y en escritorio
  const box = useRef<HTMLDivElement>(null)
  const [available, setAvailable] = useState(640)
  useEffect(() => {
    const el = box.current
    if (!el || typeof ResizeObserver === 'undefined') return
    const ro = new ResizeObserver(([e]) => setAvailable(Math.max(200, Math.floor(e.contentRect.width))))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  const totals = data.map((d) => d.values.reduce((a, b) => a + b, 0))
  const max = Math.max(1, ...totals)
  const step = Math.max(1, niceStep(max)) // recuentos: marcas enteras
  const top = Math.ceil(max / step) * step
  const ticks = Array.from({ length: Math.round(top / step) + 1 }, (_, i) => i * step)
  const slot = Math.max(MIN_SLOT, (available - LEFT) / Math.max(1, data.length))
  const width = slot * data.length
  const barW = Math.min(MAX_BAR, slot - BAR_GAP)
  const labelEvery = Math.max(1, Math.ceil(LABEL_SPACE / slot))
  const y = (v: number) => H - (v / top) * H
  const fmt = (v: number) => `${v.toLocaleString('es-ES')}${unit}`

  return (
    <figure className="space-y-2">
      <figcaption className="font-medium">{title}</figcaption>
      {series.length > 1 && (
        <ul className="flex flex-wrap gap-x-4 gap-y-1 text-sm" aria-label="Leyenda">
          {series.map((s) => (
            <li key={s.name} className="flex items-center gap-1.5">
              <span aria-hidden="true" className="inline-block h-3 w-3 rounded-sm" style={{ background: s.color }} />
              {s.name}
            </li>
          ))}
        </ul>
      )}
      <div ref={box} className="relative overflow-x-auto">
        <svg width={width + LEFT} height={H + 30} viewBox={`${-LEFT} -8 ${width + LEFT} ${H + 30}`} role="img"
          aria-label={`${title}. Los datos están en la tabla de debajo.`}>
          {ticks.map((t) => (
            <g key={t}>
              <line x1={0} x2={width} y1={y(t)} y2={y(t)} stroke="currentColor" strokeOpacity={t === 0 ? 0.35 : 0.1} />
              <text x={-6} y={y(t) + 4} textAnchor="end" fontSize={11} fill="currentColor" fillOpacity={0.6}>{t}</text>
            </g>
          ))}
          {data.map((d, i) => {
            const x = i * slot + (slot - barW) / 2
            let acc = 0
            const visible = d.values.map((v, k) => ({ v, k })).filter((s) => s.v > 0)
            return (
              <g key={d.title} onMouseEnter={() => setHover(i)} onMouseLeave={() => setHover(null)}
                onFocus={() => setHover(i)} onBlur={() => setHover(null)} tabIndex={0}
                aria-label={`${d.title}: ${series.map((s, k) => `${s.name} ${fmt(d.values[k])}`).join(', ')}`}>
                {/* zona de acierto más grande que la barra */}
                <rect x={i * slot} y={0} width={slot} height={H} fill="transparent" />
                {visible.map(({ v, k }, j) => {
                  const h = (v / top) * H
                  const yTop = y(acc + v)
                  acc += v
                  const last = j === visible.length - 1
                  const gap = j > 0 ? SEG_GAP : 0
                  return last
                    ? <path key={k} d={roundedTop(x, yTop, barW, Math.max(0, h - gap), 4)} fill={series[k].color}
                        opacity={hover === null || hover === i ? 1 : 0.55} />
                    : <rect key={k} x={x} y={yTop} width={barW} height={Math.max(0, h - gap)} fill={series[k].color}
                        opacity={hover === null || hover === i ? 1 : 0.55} />
                })}
                {i % labelEvery === 0 && (
                  <text x={x + barW / 2} y={H + 18} textAnchor="middle" fontSize={11} fill="currentColor" fillOpacity={0.7}>
                    {d.label}
                  </text>
                )}
              </g>
            )
          })}
        </svg>
        {hover !== null && (
          <div role="status" className="pointer-events-none absolute top-0 rounded-lg border border-ink/15 bg-white px-3 py-2 text-sm shadow"
            style={{ left: Math.max(0, Math.min(LEFT + hover * slot, available - 192)) }}>
            <p className="font-medium">{data[hover].title}</p>
            {series.map((s, k) => (
              <p key={s.name} className="flex items-center gap-1.5">
                <span aria-hidden="true" className="inline-block h-2.5 w-2.5 rounded-sm" style={{ background: s.color }} />
                {s.name}: {fmt(data[hover].values[k])}
              </p>
            ))}
          </div>
        )}
      </div>
      <details className="text-sm">
        <summary className="cursor-pointer text-muted">Ver como tabla</summary>
        <table className="data-table mt-2 w-full" aria-label={title}>
          <thead className="text-left text-muted">
            <tr><th className="py-1 pr-3 font-normal">Día</th>{series.map((s) => <th key={s.name} className="py-1 pr-3 text-right font-normal">{s.name}</th>)}</tr>
          </thead>
          <tbody className="divide-y divide-line">
            {data.map((d) => (
              <tr key={d.title}><td className="py-1 pr-3">{d.title}</td>{d.values.map((v, k) => <td key={k} className="py-1 pr-3 text-right">{fmt(v)}</td>)}</tr>
            ))}
          </tbody>
        </table>
      </details>
    </figure>
  )
}

/** Rectángulo con las esquinas de arriba redondeadas (el extremo del dato); la base queda recta. */
function roundedTop(x: number, y: number, w: number, h: number, r: number): string {
  const rr = Math.min(r, w / 2, h)
  return `M${x},${y + h} V${y + rr} Q${x},${y} ${x + rr},${y} H${x + w - rr} Q${x + w},${y} ${x + w},${y + rr} V${y + h} Z`
}

function niceStep(max: number): number {
  const raw = max / 4
  const pow = 10 ** Math.floor(Math.log10(raw))
  const n = raw / pow
  return (n <= 1 ? 1 : n <= 2 ? 2 : n <= 5 ? 5 : 10) * pow
}
