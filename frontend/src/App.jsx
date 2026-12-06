import { Navigate, Route, Routes } from 'react-router'
import { AuthProvider } from './auth/AuthContext.jsx'
import { RedirectHome, RequireRole } from './auth/guards.jsx'
import AppShell from './components/AppShell.jsx'
import AdminHome from './pages/AdminHome.jsx'
import Login from './pages/Login.jsx'
import OwnerHome from './pages/OwnerHome.jsx'

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route element={<AppShell />}>
          <Route element={<RequireRole perfil="ADMIN" />}>
            <Route path="/admin/*" element={<AdminHome />} />
          </Route>
          <Route element={<RequireRole perfil="PROPRIETARIO" />}>
            <Route path="/proprietario">
              <Route index element={<OwnerHome />} />
              <Route path="*" element={<Navigate to="/proprietario" replace />} />
            </Route>
          </Route>
        </Route>
        <Route path="*" element={<RedirectHome />} />
      </Routes>
    </AuthProvider>
  )
}
