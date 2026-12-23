import type {
  ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes,
} from 'react'
import { forwardRef, useId } from 'react'

/** Componentes de interfaz mínimos y accesibles (objetivos táctiles de 44 px, foco visible, etiquetas reales). */

export function FullPageMessage({ title, tone = 'neutral', children }: {
  title: string
  tone?: 'neutral' | 'alert'
  children?: ReactNode
}) {
  return (
    <main className="mx-auto flex min-h-[60vh] max-w-md flex-col justify-center px-4 py-16 text-center">
      <h1 className={`text-xl font-semibold ${tone === 'alert' ? 'text-alert' : ''}`}>{title}</h1>
      {children && <p className="mt-3 text-muted">{children}</p>}
    </main>
  )
}

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: 'primary' | 'secondary' | 'danger' | 'ghost'
  /** lg: acciones principales en el móvil (iniciar o finalizar un servicio). */
  size?: 'md' | 'lg'
}

/** Clases de los botones; también para enlaces con aspecto de botón (buttonClass). */
export function buttonClass(variant: ButtonProps['variant'] = 'primary', size: ButtonProps['size'] = 'md') {
  const styles = {
    primary: 'bg-brand text-white shadow-[0_1px_2px_rgba(143,20,20,0.25)] hover:bg-brand-strong active:bg-brand-deep',
    secondary: 'border border-line-strong bg-white text-ink shadow-[0_1px_1px_rgba(16,17,20,0.03)] hover:border-field/50 hover:bg-sunken active:bg-line',
    danger: 'border border-alert-line bg-white text-alert hover:bg-alert-soft active:bg-alert-line',
    ghost: 'text-ink hover:bg-sunken active:bg-ink/10',
  }[variant]
  const sizes = { md: 'min-h-11 px-4 text-[0.95rem]', lg: 'min-h-14 px-6 text-lg' }[size]
  return `inline-flex items-center justify-center gap-2 rounded-lg font-semibold whitespace-nowrap transition-colors duration-150 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand disabled:cursor-not-allowed disabled:opacity-55 ${sizes} ${styles}`
}

export function Button({ variant = 'primary', size = 'md', className = '', ...props }: ButtonProps) {
  return <button className={`${buttonClass(variant, size)} ${className}`} {...props} />
}

/**
 * Cabecera de cada página: título, una línea de contexto opcional y las acciones a la derecha (abajo en el móvil).
 */
export function PageHeader({ title, description, actions, back }: {
  title: ReactNode
  description?: ReactNode
  actions?: ReactNode
  /** Enlace de vuelta (p. ej. a la lista) encima del título. */
  back?: ReactNode
}) {
  return (
    <header className="flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
      <div className="min-w-0">
        {back && <div className="mb-2 text-sm">{back}</div>}
        <h1 className="page-title">{title}</h1>
        {description && <p className="mt-1.5 max-w-3xl text-muted">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </header>
  )
}

export type Tone = 'neutral' | 'ok' | 'info' | 'warn' | 'alert' | 'brand' | 'violet' | 'muted'

const TONE: Record<Tone, string> = {
  neutral: 'bg-ink/[0.06] text-ink ring-ink/10',
  ok: 'bg-ok-soft text-ok ring-ok/15',
  info: 'bg-info-soft text-info ring-info/15',
  warn: 'bg-warn-soft text-warn ring-warn/20',
  alert: 'bg-alert-soft text-alert ring-alert/15',
  brand: 'bg-brand-soft text-brand ring-brand/15',
  violet: 'bg-violet-50 text-violet-800 ring-violet-700/15',
  muted: 'bg-ink/[0.04] text-muted ring-ink/10',
}
const DOT: Record<Tone, string> = {
  neutral: 'bg-ink/50', ok: 'bg-ok', info: 'bg-info', warn: 'bg-warn-line', alert: 'bg-alert', brand: 'bg-brand',
  violet: 'bg-violet-600', muted: 'bg-subtle',
}

/** Etiqueta de estado discreta: punto de color + texto (el color nunca va solo). */
export function Badge({ tone = 'neutral', children, className = '', dot = true }: {
  tone?: Tone
  children: ReactNode
  className?: string
  dot?: boolean
}) {
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ring-1 ring-inset ${TONE[tone]} ${className}`}>
      {dot && <span aria-hidden="true" className={`h-1.5 w-1.5 shrink-0 rounded-full ${DOT[tone]}`} />}
      {children}
    </span>
  )
}

/** Lista o resultado vacío: un mensaje tranquilo dentro de una tarjeta. */
export function EmptyState({ children, action }: { children: ReactNode; action?: ReactNode }) {
  return (
    <div className="card flex flex-col items-center gap-3 px-6 py-10 text-center text-muted">
      <p>{children}</p>
      {action}
    </div>
  )
}

interface FieldProps {
  label: string
  error?: string
  hint?: string
}

interface InputDecorations {
  /** Icono decorativo a la izquierda (aria-hidden). */
  icon?: ReactNode
  /** Control a la derecha dentro del campo (p. ej. mostrar u ocultar la contraseña). */
  trailing?: ReactNode
  /** Clases extra del propio input (tamaño, fondo). */
  inputClassName?: string
}

export const TextField = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement> & FieldProps & InputDecorations>(
  function TextField({ label, error, hint, className = '', icon, trailing, inputClassName = '', ...props }, ref) {
    const id = useId()
    const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined
    return (
      <div className={className}>
        <label htmlFor={id} className="block text-sm font-medium text-ink">
          {label}
        </label>
        <div className="relative mt-1.5">
          {icon && (
            <span aria-hidden="true" className={`pointer-events-none absolute inset-y-0 left-3 flex items-center ${error ? 'text-alert' : 'text-muted'}`}>
              {icon}
            </span>
          )}
          <input
            ref={ref}
            id={id}
            aria-invalid={error ? true : undefined}
            aria-describedby={describedBy}
            className={`block min-h-11 w-full rounded-lg border bg-white text-base transition-[border-color,box-shadow] duration-150 outline-none hover:border-ink/40 focus-visible:border-brand focus-visible:ring-3 focus-visible:ring-brand/15 ${icon ? 'pl-10' : 'pl-3'} ${trailing ? 'pr-12' : 'pr-3'} ${error ? 'border-alert' : 'border-field'} ${inputClassName}`}
            {...props}
          />
          {trailing && <span className="absolute inset-y-0 right-1 flex items-center">{trailing}</span>}
        </div>
        {hint && !error && <p id={`${id}-hint`} className="mt-1.5 text-sm text-muted">{hint}</p>}
        {error && <p id={`${id}-error`} className="mt-1.5 text-sm text-alert">{error}</p>}
      </div>
    )
  },
)

export const SelectField = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement> & FieldProps>(
  function SelectField({ label, error, className = '', children, ...props }, ref) {
    const id = useId()
    return (
      <div className={className}>
        <label htmlFor={id} className="block text-sm font-medium text-ink">
          {label}
        </label>
        <select
          ref={ref}
          id={id}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : undefined}
          className={`mt-1.5 block min-h-11 w-full rounded-lg border bg-white px-3 text-base transition-[border-color,box-shadow] duration-150 outline-none hover:border-ink/40 focus-visible:border-brand focus-visible:ring-3 focus-visible:ring-brand/15 ${error ? 'border-alert' : 'border-field'}`}
          {...props}
        >
          {children}
        </select>
        {error && <p id={`${id}-error`} className="mt-1 text-sm text-alert">{error}</p>}
      </div>
    )
  },
)

export function Alert({ tone = 'alert', children }: { tone?: 'alert' | 'info' | 'success'; children: ReactNode }) {
  const styles = {
    alert: 'border-alert-line bg-alert-soft text-alert',
    info: 'border-info/15 bg-info-soft text-info',
    success: 'border-ok/20 bg-ok-soft text-ok',
  }[tone]
  return (
    <p role={tone === 'alert' ? 'alert' : 'status'} className={`flex items-start gap-2.5 rounded-xl border p-3.5 ${styles}`}>
      {tone === 'alert' && (
        // Los errores llevan icono: el rojo también es el color de la marca y no basta para distinguirlos
        <svg viewBox="0 0 20 20" aria-hidden="true" className="mt-0.5 h-4 w-4 shrink-0" fill="currentColor">
          <path d="M10 1.5 19 18H1L10 1.5Zm-1 6v5h2v-5H9Zm0 6.5v2h2v-2H9Z" />
        </svg>
      )}
      <span>{children}</span>
    </p>
  )
}

export const TextArea = forwardRef<HTMLTextAreaElement, TextareaHTMLAttributes<HTMLTextAreaElement> & FieldProps>(
  function TextArea({ label, error, hint, className = '', ...props }, ref) {
    const id = useId()
    const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined
    return (
      <div className={className}>
        <label htmlFor={id} className="block text-sm font-medium text-ink">
          {label}
        </label>
        <textarea
          ref={ref}
          id={id}
          rows={3}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy}
          className={`mt-1.5 block w-full rounded-lg border bg-white px-3 py-2 text-base transition-[border-color,box-shadow] duration-150 outline-none hover:border-ink/40 focus-visible:border-brand focus-visible:ring-3 focus-visible:ring-brand/15 ${error ? 'border-alert' : 'border-field'}`}
          {...props}
        />
        {hint && !error && <p id={`${id}-hint`} className="mt-1.5 text-sm text-muted">{hint}</p>}
        {error && <p id={`${id}-error`} className="mt-1.5 text-sm text-alert">{error}</p>}
      </div>
    )
  },
)

/** Iniciales de una persona en un círculo (decorativo: el nombre va siempre al lado). */
export function Avatar({ name, size = 'sm' }: { name: string; size?: 'sm' | 'md' }) {
  const initials = name.split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]?.toUpperCase()).join('')
  return (
    <span aria-hidden="true" className={`inline-flex shrink-0 items-center justify-center rounded-full bg-ink/[0.07] font-semibold text-ink/80 ${
      size === 'sm' ? 'h-7 w-7 text-[0.7rem]' : 'h-9 w-9 text-sm'}`}>
      {initials}
    </span>
  )
}

/** Contenedor de un selector segmentado (vista, filtro de estado…): botones con aria-pressed dentro. */
export function Segmented({ label, children }: { label: string; children: ReactNode }) {
  return <div role="group" aria-label={label} className="inline-flex flex-wrap rounded-lg bg-sunken p-1 ring-1 ring-inset ring-line">{children}</div>
}

/** Botón de un selector segmentado. */
export function SegmentButton({ pressed, className = '', ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { pressed: boolean }) {
  return (
    <button type="button" aria-pressed={pressed}
      className={`inline-flex min-h-10 items-center gap-2 rounded-md px-4 text-sm font-semibold transition-colors focus-visible:outline-2 focus-visible:outline-brand ${
        pressed ? 'bg-white text-ink shadow-card ring-1 ring-line' : 'text-muted hover:text-ink'} ${className}`}
      {...props} />
  )
}
