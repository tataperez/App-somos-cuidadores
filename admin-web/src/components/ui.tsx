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
    primary: 'bg-pine text-white hover:bg-pine/90',
    secondary: 'border border-ink/20 bg-white text-ink hover:bg-ink/5',
    danger: 'border border-alert/40 bg-white text-alert hover:bg-alert-soft',
  }[variant]
  return (
    <button
      className={`inline-flex min-h-11 items-center justify-center rounded-md px-4 font-medium focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-pine disabled:cursor-not-allowed disabled:opacity-60 ${styles} ${className}`}
      {...props}
    />
  )
}

interface FieldProps {
  label: string
  error?: string
  hint?: string
}

export const TextField = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement> & FieldProps>(
  function TextField({ label, error, hint, className = '', ...props }, ref) {
    const id = useId()
    const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined
    return (
      <div className={className}>
        <label htmlFor={id} className="block text-sm font-medium">
          {label}
        </label>
        <input
          ref={ref}
          id={id}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy}
          className={`mt-1 block min-h-11 w-full rounded-md border bg-white px-3 text-base focus-visible:outline-2 focus-visible:outline-pine ${error ? 'border-alert' : 'border-ink/25'}`}
          {...props}
        />
        {hint && !error && <p id={`${id}-hint`} className="mt-1 text-sm text-ink/60">{hint}</p>}
        {error && <p id={`${id}-error`} className="mt-1 text-sm text-alert">{error}</p>}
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
          className={`mt-1 block min-h-11 w-full rounded-md border bg-white px-3 text-base focus-visible:outline-2 focus-visible:outline-pine ${error ? 'border-alert' : 'border-ink/25'}`}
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
    info: 'bg-pine-soft text-ink',
    success: 'bg-pine-soft text-pine',
  }[tone]
  return (
    <p role={tone === 'alert' ? 'alert' : 'status'} className={`rounded-md p-3 ${styles}`}>
      {children}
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
          className={`mt-1 block w-full rounded-md border bg-white px-3 py-2 text-base focus-visible:outline-2 focus-visible:outline-pine ${error ? 'border-alert' : 'border-ink/25'}`}
          {...props}
        />
        {hint && !error && <p id={`${id}-hint`} className="mt-1 text-sm text-ink/60">{hint}</p>}
        {error && <p id={`${id}-error`} className="mt-1 text-sm text-alert">{error}</p>}
      </div>
    )
  },
)
