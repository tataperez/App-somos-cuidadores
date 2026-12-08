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
      {children && <p className="mt-3 text-ink/70">{children}</p>}
    </main>
  )
}

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & { variant?: 'primary' | 'secondary' | 'danger' }

export function Button({ variant = 'primary', className = '', ...props }: ButtonProps) {
  const styles = {
    primary: 'bg-brand text-white shadow-sm hover:bg-brand-strong',
    secondary: 'border border-ink/20 bg-white text-ink hover:bg-ink/5',
    danger: 'border border-alert/40 bg-white text-alert hover:bg-alert-soft',
  }[variant]
  return (
    <button
      className={`inline-flex min-h-11 items-center justify-center rounded-md px-4 font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand disabled:cursor-not-allowed disabled:opacity-60 ${styles} ${className}`}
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
            <span aria-hidden="true" className={`pointer-events-none absolute inset-y-0 left-3 flex items-center ${error ? 'text-alert' : 'text-ink/45'}`}>
              {icon}
            </span>
          )}
          <input
            ref={ref}
            id={id}
            aria-invalid={error ? true : undefined}
            aria-describedby={describedBy}
            className={`block min-h-11 w-full rounded-md border bg-white text-base focus-visible:outline-2 focus-visible:outline-brand ${icon ? 'pl-10' : 'pl-3'} ${trailing ? 'pr-12' : 'pr-3'} ${error ? 'border-alert' : 'border-ink/25'} ${inputClassName}`}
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
          className={`mt-1 block min-h-11 w-full rounded-md border bg-white px-3 text-base focus-visible:outline-2 focus-visible:outline-brand ${error ? 'border-alert' : 'border-ink/25'}`}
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
    alert: 'bg-alert-soft text-alert',
    info: 'bg-brand-soft text-ink',
    success: 'bg-ok-soft text-ok',
  }[tone]
  return (
    <p role={tone === 'alert' ? 'alert' : 'status'} className={`flex items-start gap-2 rounded-md p-3 ${styles}`}>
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
          className={`mt-1 block w-full rounded-md border bg-white px-3 py-2 text-base focus-visible:outline-2 focus-visible:outline-brand ${error ? 'border-alert' : 'border-ink/25'}`}
          {...props}
        />
        {hint && !error && <p id={`${id}-hint`} className="mt-1 text-sm text-ink/60">{hint}</p>}
        {error && <p id={`${id}-error`} className="mt-1 text-sm text-alert">{error}</p>}
      </div>
    )
  },
)
