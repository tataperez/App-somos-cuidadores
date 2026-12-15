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

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & { variant?: 'primary' | 'secondary' | 'danger' }

export function Button({ variant = 'primary', className = '', ...props }: ButtonProps) {
  const styles = {
    primary: 'bg-brand text-white shadow-[0_1px_2px_rgba(143,20,20,0.25)] hover:bg-brand-strong active:bg-brand-deep',
    secondary: 'border border-line-strong bg-white text-ink hover:border-field/60 hover:bg-paper active:bg-line',
    danger: 'border border-alert-line bg-white text-alert hover:bg-alert-soft active:bg-alert-line',
  }[variant]
  return (
    <button
      className={`inline-flex min-h-11 items-center justify-center rounded-lg px-4 font-semibold transition-colors duration-150 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand disabled:cursor-not-allowed disabled:opacity-60 ${styles} ${className}`}
      {...props}
    />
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
        <label htmlFor={id} className="block text-sm font-medium">
          {label}
        </label>
        <div className="relative mt-1">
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
            className={`block min-h-11 w-full rounded-lg border bg-white text-base transition-[border-color,box-shadow] duration-150 outline-none focus-visible:border-brand focus-visible:ring-2 focus-visible:ring-brand/30 ${icon ? 'pl-10' : 'pl-3'} ${trailing ? 'pr-12' : 'pr-3'} ${error ? 'border-alert' : 'border-field'} ${inputClassName}`}
            {...props}
          />
          {trailing && <span className="absolute inset-y-0 right-1 flex items-center">{trailing}</span>}
        </div>
        {hint && !error && <p id={`${id}-hint`} className="mt-1 text-sm text-ink/60">{hint}</p>}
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
        <label htmlFor={id} className="block text-sm font-medium">
          {label}
        </label>
        <select
          ref={ref}
          id={id}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : undefined}
          className={`mt-1 block min-h-11 w-full rounded-lg border bg-white px-3 text-base transition-[border-color,box-shadow] duration-150 outline-none focus-visible:border-brand focus-visible:ring-2 focus-visible:ring-brand/30 ${error ? 'border-alert' : 'border-field'}`}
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
    info: 'border-line bg-white text-ink',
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
        <label htmlFor={id} className="block text-sm font-medium">
          {label}
        </label>
        <textarea
          ref={ref}
          id={id}
          rows={3}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy}
          className={`mt-1 block w-full rounded-lg border bg-white px-3 py-2 text-base transition-[border-color,box-shadow] duration-150 outline-none focus-visible:border-brand focus-visible:ring-2 focus-visible:ring-brand/30 ${error ? 'border-alert' : 'border-field'}`}
          {...props}
        />
        {hint && !error && <p id={`${id}-hint`} className="mt-1 text-sm text-ink/60">{hint}</p>}
        {error && <p id={`${id}-error`} className="mt-1 text-sm text-alert">{error}</p>}
      </div>
    )
  },
)
