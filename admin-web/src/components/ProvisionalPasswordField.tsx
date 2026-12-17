import { forwardRef, type InputHTMLAttributes } from 'react'
import { Button, TextField } from './ui'

/**
 * Campo de contraseña provisional para la oficina: VISIBLE (no con puntos), para que no haya erratas invisibles ni
 * autorrelleno del navegador (que podía poner la contraseña guardada de la propia oficina sin que se viera).
 * Se propone una generada; se puede generar otra o escribir una propia.
 */
const ProvisionalPasswordField = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement> & {
  label: string
  error?: string
  onGenerate: () => void
}>(function ProvisionalPasswordField({ label, error, onGenerate, className = '', ...props }, ref) {
  return (
    <div className={`flex flex-wrap items-end gap-2 ${className}`}>
      <TextField ref={ref} label={label} type="text" autoComplete="off" spellCheck={false} autoCapitalize="off"
        data-lpignore="true" data-1p-ignore="true" data-bwignore="true"
        hint="Visible a propósito: apúntala o díctasela tal cual. Al entrar, la app le pedirá elegir una propia."
        inputClassName="font-mono tracking-wider" className="min-w-64 flex-1" error={error} {...props} />
      <Button type="button" variant="secondary" onClick={onGenerate}>Generar otra</Button>
    </div>
  )
})

export default ProvisionalPasswordField
