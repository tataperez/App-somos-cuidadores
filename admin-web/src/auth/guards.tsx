import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import type { Permission, Role } from '../api/types'
import { FullPageMessage } from '../components/ui'
import { homePathFor, useAuth } from './AuthProvider'

/** Exige sesión; si no la hay, lleva al login recordando a dónde se quería ir. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, user } = useAuth()
  const location = useLocation()
  if (status === 'loading') return <FullPageMessage title="Cargando…" />
  if (status === 'anonymous') {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />
  }
  // Con contraseña provisional no se puede usar la app hasta cambiarla
  if (user?.mustChangePassword && location.pathname !== CHANGE_PASSWORD_PATH) {
    return <Navigate to={CHANGE_PASSWORD_PATH} replace />
  }
  return children
}

export const CHANGE_PASSWORD_PATH = '/cambiar-contrasena'

/** Restringe una zona a ciertos roles; si no corresponde, redirige a la pantalla de inicio del usuario. */
export function RequireRole({ roles, children }: { roles: Role[]; children: ReactNode }) {
  const { user } = useAuth()
  if (!user) return null
  if (!roles.includes(user.role)) return <Navigate to={homePathFor(user)} replace />
  return children
}

/** Restringe una pantalla a un permiso. El servidor lo vuelve a comprobar: esto solo evita pantallas inútiles. */
export function RequirePermission({ permission, children }: { permission: Permission; children: ReactNode }) {
  const { can } = useAuth()
  if (!can(permission)) {
    return (
      <FullPageMessage title="Sin permiso" tone="alert">
        No tienes permiso para ver esta sección. Si crees que es un error, habla con la administración.
      </FullPageMessage>
    )
  }
  return children
}
