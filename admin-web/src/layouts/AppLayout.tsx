import { Suspense } from 'react'
import { Link, NavLink, Outlet } from 'react-router'
import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { LogoMark } from '../components/Brand'
import NotificationBell from '../components/NotificationBell'

export interface NavItem {
  to: string
  label: string
  /** Visible solo si el usuario tiene este permiso. */
  show?: boolean
}

/** Estructura común: cabecera con la persona y su rol, navegación y contenido. Se adapta a móvil. */
export default function AppLayout({ nav }: { nav: NavItem[] }) {
  const { user, logout } = useAuth()
  const items = nav.filter((i) => i.show !== false)

  return (
    <div className="min-h-dvh">
      <header className="border-t-4 border-t-brand-bright border-b border-b-ink/10 bg-white shadow-[0_1px_8px_rgba(43,37,39,0.05)] print:hidden">
        <div className="mx-auto flex max-w-5xl items-center justify-between gap-3 px-4 py-3">
          <Link to={user?.role === 'TRABAJADOR' ? '/trabajador' : '/panel'} aria-label="Somos Cuidadores PV — inicio"
            className="rounded-md focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand">
            <LogoMark />
          </Link>
          <div className="flex items-center gap-2 text-sm sm:gap-3">
            <NotificationBell to={user?.role === 'TRABAJADOR' ? '/trabajador/avisos' : '/panel/avisos'} />
            <span className="hidden text-right leading-tight sm:block">
              <span className="block font-medium">{user?.fullName}</span>
              <span className="block text-ink/60">{user && ROLE_LABEL[user.role]}</span>
            </span>
            <button
              type="button"
              onClick={() => void logout()}
              className="min-h-11 rounded-md border border-ink/20 px-3 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand"
            >
              Cerrar sesión
            </button>
          </div>
        </div>
        <nav aria-label="Principal" className="mx-auto max-w-5xl overflow-x-auto px-2">
          <ul className="flex gap-1">
            {items.map((item) => (
              <li key={item.to}>
                <NavLink
                  to={item.to}
                  end={item.to === '/panel' || item.to === '/trabajador'}
                  className={({ isActive }) =>
                    `inline-flex min-h-11 items-center whitespace-nowrap border-b-2 px-3 ${
                      isActive ? 'border-brand font-semibold text-brand' : 'border-transparent text-ink/70 hover:border-brand/30 hover:text-ink'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>
      </header>
      <main className="mx-auto max-w-5xl px-4 py-6">
        <Suspense fallback={<p>Cargando…</p>}>
          <Outlet />
        </Suspense>
      </main>
    </div>
  )
}
