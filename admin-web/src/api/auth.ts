import { apiFetch, setAccessToken } from './http'
import type { Role, TokenResponse, User, UserStatus } from './types'

export async function login(email: string, password: string): Promise<TokenResponse> {
  const data = await apiFetch<TokenResponse>('/api/v1/auth/login', {
    method: 'POST',
    body: { email, password },
    auth: false,
  })
  setAccessToken(data.accessToken)
  return data
}

export async function logout(): Promise<void> {
  try {
    await apiFetch<void>('/api/v1/auth/logout', { method: 'POST', auth: false })
  } finally {
    setAccessToken(null)
  }
}

export function me(): Promise<User> {
  return apiFetch<User>('/api/v1/auth/me')
}

export async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
  await apiFetch<void>('/api/v1/auth/password', { method: 'POST', body: { currentPassword, newPassword } })
  setAccessToken(null) // el backend cierra todas las sesiones
}

export function listUsers(): Promise<User[]> {
  return apiFetch<User[]>('/api/v1/users')
}

export interface NewUser {
  email: string
  fullName: string
  role: Role
  password: string
}

export function createUser(user: NewUser): Promise<User> {
  return apiFetch<User>('/api/v1/users', { method: 'POST', body: user })
}

export interface UserChanges {
  fullName?: string
  role?: Role
  status?: UserStatus
  newPassword?: string
}

export function updateUser(id: string, changes: UserChanges): Promise<User> {
  return apiFetch<User>(`/api/v1/users/${id}`, { method: 'PATCH', body: changes })
}
