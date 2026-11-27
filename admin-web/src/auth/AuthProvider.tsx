import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import * as authApi from '../api/auth'
import { refreshSession, setAccessToken, setSessionExpiredHandler } from '../api/http'
import type { Permission, User } from '../api/types'

type Status = 'loading' | 'anonymous' | 'authenticated'

interface AuthContextValue {
  status: Status
  user: User | null
  /** Motivo por el que se volvió al login (sesión caducada, contraseña cambiada...). */
  notice: string | null
  login: (email: string, password: string) => Promise<User>
  logout: () => Promise<void>
  /** Tras cambiar la contraseña el servidor cierra todas las sesiones. */
  endSession: (notice: string) => void
  can: (permission: Permission) => boolean
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<Status>('loading')
  const [user, setUser] = useState<User | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const endSession = useCallback((message: string | null) => {
    setAccessToken(null)
    setUser(null)
    setStatus('anonymous')
    setNotice(message)
  }, [])

  // Al abrir la app: si hay cookie de sesión válida, se recupera sin pedir la contraseña.
  useEffect(() => {
    let cancelled = false
    refreshSession().then((session) => {
      if (cancelled) return
      if (session) {
        setUser(session.user)
        setStatus('authenticated')
      } else {
        setStatus('anonymous')
      }
    })
    setSessionExpiredHandler(() => endSession('Tu sesión ha caducado. Vuelve a iniciar sesión.'))
    return () => {
      cancelled = true
      setSessionExpiredHandler(null)
    }
  }, [endSession])

  const login = useCallback(async (email: string, password: string) => {
    const data = await authApi.login(email, password)
    setUser(data.user)
    setNotice(null)
    setStatus('authenticated')
    return data.user
  }, [])

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } finally {
      endSession(null)
    }
  }, [endSession])

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      user,
      notice,
      login,
      logout,
      endSession: (message: string) => endSession(message),
      can: (permission) => user?.permissions.includes(permission) ?? false,
    }),
    [status, user, notice, login, logout, endSession],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth debe usarse dentro de <AuthProvider>')
  return ctx
}

/** Pantalla de inicio según el rol: la oficina va al panel; el personal de campo, a su agenda. */
export function homePathFor(user: Pick<User, 'role'>): string {
  return user.role === 'TRABAJADOR' ? '/trabajador' : '/panel'
}
