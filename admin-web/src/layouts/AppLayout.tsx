import { Suspense, useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet } from 'react-router'
import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { LogoMark } from '../components/Brand'
import { CloseIcon, LogOutIcon, MenuIcon } from '../components/icons'
import NotificationBell from '../components/NotificationBell'

export interface NavItem {
  to: string
  label: string
  /** Visible solo si el usuario tiene este permiso. */
  show?: boolean
}

/** Con más secciones que estas, en pantallas estrechas el menú se recoge en un botón (no cabe sin desplazarse). */
const MAX_TABS_ON_PHONE = 3

/**
 * Estructura común: cabecera con la persona y su rol, navegación y contenido.
 * En pantallas anchas (≥ 1280 px), pestañas. En móvil, tableta y portátil pequeño (y en la app instalada), si hay muchas secciones,
 * menú desplegable con botón de hamburguesa; con pocas (agenda del trabajador) siguen las pestañas.
 */
export default function AppLayout({ nav }: { nav: NavItem[] }) {
  const { user, logout } = useAuth()
  const items = nav.filter((i) => i.show !== false)
  const collapsible = items.length > MAX_TABS_ON_PHONE
  const account = items.find((i) => i.to.endsWith('/cuenta'))
  const [open, setOpen] = useState(false)
  const toggleRef = useRef<HTMLButtonElement>(null)
  const firstLinkRef = useRef<HTMLAnchorElement>(null)

  useEffect(() => {
    if (!open) return
    firstLinkRef.current?.focus()
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false)
        toggleRef.current?.focus()
      }
    }
    // Si se ensancha la ventana (girar la tableta), el menú desplegable ya no aplica
    const wide = window.matchMedia?.('(min-width: 1280px)')
    const onWide = () => { if (wide?.matches) setOpen(false) }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    document.addEventListener('keydown', onKey)
    wide?.addEventListener('change', onWide)
    return () => {
      document.body.style.overflow = previousOverflow
      document.removeEventListener('keydown', onKey)
      wide?.removeEventListener('change', onWide)
    }
  }, [open])

  const home = user?.role === 'TRABAJADOR' ? '/trabajador' : '/panel'
  const isEnd = (to: string) => to === '/panel' || to === '/trabajador'

  return (
    <div className="min-h-dvh">
      <header className="relative z-30 border-t-[3px] border-t-brand border-b border-b-line bg-white shadow-[0_1px_3px_rgba(0,0,0,0.04)] print:hidden">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-3 px-4 py-3 sm:px-6">
          <Link to={home} aria-label="Somos Cuidadores PV — inicio" onClick={() => setOpen(false)}
            className="rounded-md focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand">
            <LogoMark />
          </Link>
          <div className="flex items-center gap-2 text-sm sm:gap-3">
            <NotificationBell to={user?.role === 'TRABAJADOR' ? '/trabajador/avisos' : '/panel/avisos'} />
            {collapsible && account ? (
              // Con muchas secciones, «Mi cuenta» sale de las pestañas y se abre desde el nombre (si no, no caben en una línea)
              <NavLink to={account.to} title="Mi cuenta"
                className={({ isActive }) => `hidden rounded-lg px-2.5 py-1 text-right leading-tight transition-colors hover:bg-paper focus-visible:outline-2 focus-visible:outline-brand xl:block ${isActive ? 'bg-brand-soft' : ''}`}>
                <span className="block font-bold">{user?.fullName}</span>
                <span className="block text-muted">{user && ROLE_LABEL[user.role]} · <span className="text-brand underline decoration-brand/30 underline-offset-2">Mi cuenta</span></span>
              </NavLink>
            ) : (
              <span className="hidden text-right leading-tight sm:block">
                <span className="block font-bold">{user?.fullName}</span>
                <span className="block text-muted">{user && ROLE_LABEL[user.role]}</span>
              </span>
            )}
            <button
              type="button"
              onClick={() => void logout()}
              className={`min-h-11 items-center gap-2 rounded-lg border border-line-strong px-3.5 font-semibold transition-colors hover:border-field/60 hover:bg-paper focus-visible:outline-2 focus-visible:outline-brand ${collapsible ? 'hidden xl:inline-flex' : 'inline-flex'}`}
            >
              <LogOutIcon className="hidden h-4.5 w-4.5 text-muted sm:block" />
              Cerrar sesión
            </button>
            {collapsible && (
              <button
                ref={toggleRef}
                type="button"
                aria-label="Menú"
                aria-expanded={open}
                aria-controls="menu-movil"
                onClick={() => setOpen((o) => !o)}
                className="inline-flex h-11 w-11 items-center justify-center rounded-lg border border-line-strong text-ink transition-colors hover:bg-paper focus-visible:outline-2 focus-visible:outline-brand xl:hidden"
              >
                {open ? <CloseIcon className="h-6 w-6" /> : <MenuIcon className="h-6 w-6" />}
              </button>
            )}
          </div>
        </div>

        {/* Pestañas: en pantallas anchas; en móvil y tableta solo si son pocas. Con muchas, pasan a una
            segunda línea en vez de quedar escondidas tras un desplazamiento lateral. */}
        <nav aria-label="Principal" className={`mx-auto max-w-7xl px-2 sm:px-4 ${collapsible ? 'hidden xl:block' : 'overflow-x-auto'}`}>
          <ul className={`flex ${collapsible ? 'flex-wrap' : 'gap-1'}`}>
            {(collapsible ? items.filter((i) => i !== account) : items).map((item) => (
              <li key={item.to}>
                <NavLink
                  to={item.to}
                  end={isEnd(item.to)}
                  className={({ isActive }) =>
                    `inline-flex min-h-11 items-center whitespace-nowrap border-b-2 font-medium transition-colors duration-150 ${collapsible ? 'px-2.5 text-[0.95rem]' : 'px-3'} ${
                      isActive ? 'border-brand font-semibold text-brand' : 'border-transparent text-muted hover:border-line-strong hover:text-ink'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>

        {collapsible && open && (
          <nav id="menu-movil" aria-label="Menú principal"
            className="absolute inset-x-0 top-full max-h-[calc(100dvh-5.5rem)] animate-page-in overflow-y-auto border-b border-line bg-white shadow-[0_16px_32px_-16px_rgba(31,29,27,0.3)] xl:hidden">
            <ul className="mx-auto max-w-7xl px-2 py-2">
              {items.map((item, i) => (
                <li key={item.to}>
                  <NavLink
                    ref={i === 0 ? firstLinkRef : undefined}
                    to={item.to}
                    end={isEnd(item.to)}
                    onClick={() => setOpen(false)}
                    className={({ isActive }) =>
                      `flex min-h-12 items-center rounded-lg border-l-4 px-4 text-base font-medium transition-colors focus-visible:outline-2 focus-visible:outline-brand ${
                        isActive ? 'border-brand bg-brand-soft font-semibold text-brand' : 'border-transparent text-ink hover:bg-paper'
                      }`
                    }
                  >
                    {item.label}
                  </NavLink>
                </li>
              ))}
            </ul>
            <div className="mx-auto flex max-w-7xl items-center justify-between gap-3 border-t border-line px-4 py-3 text-sm">
              <span className="min-w-0 leading-tight">
                <span className="block truncate font-bold">{user?.fullName}</span>
                <span className="block text-muted">{user && ROLE_LABEL[user.role]}</span>
              </span>
              <button
                type="button"
                onClick={() => void logout()}
                className="inline-flex min-h-11 shrink-0 items-center gap-2 rounded-lg border border-line-strong px-3.5 font-semibold transition-colors hover:bg-paper focus-visible:outline-2 focus-visible:outline-brand"
              >
                <LogOutIcon className="h-4.5 w-4.5 text-muted" />
                Cerrar sesión
              </button>
            </div>
          </nav>
        )}
      </header>

      {collapsible && open && (
        <div aria-hidden="true" onClick={() => setOpen(false)} className="fixed inset-0 z-20 animate-page-in bg-ink/30 backdrop-blur-[1px] xl:hidden" />
      )}

      <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6 sm:py-8">
        <Suspense fallback={<p>Cargando…</p>}>
          <Outlet />
        </Suspense>
      </main>
    </div>
  )
}
