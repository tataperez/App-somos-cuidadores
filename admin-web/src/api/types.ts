export type Role = 'ADMINISTRADOR' | 'COORDINADOR' | 'TRABAJADOR'
export type UserStatus = 'ACTIVO' | 'DESACTIVADO'
export type Permission =
  | 'USUARIOS_GESTIONAR'
  | 'CLIENTES_GESTIONAR'
  | 'TRABAJADORES_GESTIONAR'
  | 'SERVICIOS_GESTIONAR'
  | 'CALENDARIO_VER_TODO'
  | 'TARIFAS_GESTIONAR'
  | 'LIQUIDACIONES_GESTIONAR'
  | 'AUDITORIA_VER'
  | 'AGENDA_PROPIA'

export interface User {
  id: string
  email: string
  fullName: string
  role: Role
  status: UserStatus
  permissions: Permission[]
  locked: boolean
  lastLoginAt: string | null
  createdAt: string
}

export interface TokenResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresAt: string
  user: User
}

export const ROLE_LABEL: Record<Role, string> = {
  ADMINISTRADOR: 'Administración',
  COORDINADOR: 'Coordinación',
  TRABAJADOR: 'Trabajador/a',
}

export const STATUS_LABEL: Record<UserStatus, string> = {
  ACTIVO: 'Activo',
  DESACTIVADO: 'Desactivado',
}
