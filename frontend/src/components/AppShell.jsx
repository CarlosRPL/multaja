import { Link, Outlet } from 'react-router'
import { useAuth } from '../auth/AuthContext.jsx'
import { homeFor } from '../lib/session.js'
import Button from './Button.jsx'

export default function AppShell() {
  const { usuario, signOut } = useAuth()
  // Without a session the guard redirects; avoid flashing an empty header meanwhile.
  if (!usuario) return <Outlet />
  return (
    <>
      <header className="h-16 border-b border-line bg-inset">
        <div className="mx-auto flex h-full max-w-[960px] items-center justify-between gap-2 px-4 sm:px-6">
          <Link to={usuario ? homeFor(usuario.perfil) : '/login'} className="font-serif text-xl font-semibold text-ink-strong hover:text-accent">
            MultaJá
          </Link>
          <div className="flex min-w-0 items-center gap-2">
            <span
              className="max-w-[160px] truncate text-sm font-semibold text-ink sm:max-w-[280px]"
              title={usuario?.nome}
            >
              {usuario?.nome}
            </span>
            <Button variant="outline" className="min-w-16 shrink-0 px-4" onClick={signOut}>
              Sair
            </Button>
          </div>
        </div>
      </header>
      <main className="mx-auto max-w-[960px] px-4 py-6 sm:px-6 sm:py-8">
        <Outlet />
      </main>
    </>
  )
}
