/**
 * Contraseña provisional que pone la oficina (alta, acceso o restablecimiento): 14 caracteres en grupos
 * («Ab3d-Kx7m-Qp9r»), fácil de dictar, sin caracteres que se confunden (0/O, 1/l/I). Cumple la política de
 * contraseñas (12–64) y la persona debe cambiarla al entrar. Mismo formato que la que genera el servidor.
 */
const ALPHABET = 'abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'

export function generateProvisionalPassword(): string {
  const bytes = new Uint32Array(12)
  crypto.getRandomValues(bytes)
  let out = ''
  bytes.forEach((b, i) => {
    if (i > 0 && i % 4 === 0) out += '-'
    out += ALPHABET[b % ALPHABET.length]
  })
  return out
}
