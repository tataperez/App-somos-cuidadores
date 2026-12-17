import { forwardRef, useState, type InputHTMLAttributes } from 'react'
import { EyeIcon, EyeOffIcon, LockIcon } from './icons'
import { TextField } from './ui'

/**
 * Campo de contraseña con botón para ver lo escrito (como en la pantalla de entrada): evita erratas invisibles al
 * escribir o pegar una contraseña provisional o elegir la nueva.
 */
const PasswordField = forwardRef<HTMLInputElement, Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> & {
  label: string
  error?: string
  hint?: string
}>(function PasswordField(props, ref) {
  const [visible, setVisible] = useState(false)
  const what = props.label.toLowerCase()
  return (
    <TextField ref={ref} {...props} type={visible ? 'text' : 'password'} icon={<LockIcon />}
      spellCheck={false} autoCapitalize="off"
      trailing={
        <button type="button" aria-pressed={visible} onClick={() => setVisible((v) => !v)}
          className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-muted transition-colors hover:bg-paper hover:text-ink focus-visible:outline-2 focus-visible:outline-brand">
          {visible ? <EyeOffIcon /> : <EyeIcon />}
          <span className="sr-only">{visible ? `Ocultar ${what}` : `Mostrar ${what}`}</span>
        </button>
      } />
  )
})

export default PasswordField
