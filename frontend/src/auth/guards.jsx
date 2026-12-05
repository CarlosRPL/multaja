import { Navigate, Outlet } from 'react-router'
import { homeFor } from '../lib/session.js'
import { useAuth } from './AuthContext.jsx'

// Client-side guard is UX only; the gateway/services authorize every API call.
export function RequireRole({ perfil }) {
  const { session } = useAuth()
  if (!session) return <Navigate to="/login" replace />
  if (session.usuario.perfil !== perfil) {
    return <Navigate to={homeFor(session.usuario.perfil)} replace />
  }
  return <Outlet />
}

export function RedirectHome() {
  const { session } = useAuth()
  return <Navigate to={session ? homeFor(session.usuario.perfil) : '/login'} replace />
}
