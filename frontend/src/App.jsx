import { Route, Routes } from 'react-router'
import { AuthProvider } from './auth/AuthContext.jsx'
import Login from './pages/Login.jsx'
import { homeFor, loadSession } from './lib/session.js'
import { Navigate } from 'react-router'

function AreaPlaceholder({ title }) {
  return (
    <main className="mx-auto w-full max-w-[960px] px-4 py-6 sm:px-6 sm:py-8">
      <h1 className="text-xl leading-[1.2] font-semibold">{title}</h1>
    </main>
  )
}

function RedirectHome() {
  const session = loadSession()
  return <Navigate to={session ? homeFor(session.usuario.perfil) : '/login'} replace />
}

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="/admin/*" element={<AreaPlaceholder title="Área do Administrador" />} />
        <Route path="/proprietario/*" element={<AreaPlaceholder title="Minhas notificações" />} />
        <Route path="*" element={<RedirectHome />} />
      </Routes>
    </AuthProvider>
  )
}
