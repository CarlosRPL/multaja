import { Navigate, Route, Routes } from 'react-router'
import { AuthProvider } from './auth/AuthContext.jsx'
import { RedirectHome, RequireRole } from './auth/guards.jsx'
import AppShell from './components/AppShell.jsx'
import AdminNotificationDetail from './pages/AdminNotificationDetail.jsx'
import AdminNotifications from './pages/AdminNotifications.jsx'
import Login from './pages/Login.jsx'
import NewNotification from './pages/NewNotification.jsx'
import OwnerHome from './pages/OwnerHome.jsx'
import OwnerNotificationDetail from './pages/OwnerNotificationDetail.jsx'

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route element={<AppShell />}>
          <Route element={<RequireRole perfil="ADMIN" />}>
            <Route path="/admin">
              <Route index element={<AdminNotifications />} />
              <Route path="notificacoes/nova" element={<NewNotification />} />
              <Route path="notificacoes/:id" element={<AdminNotificationDetail />} />
              <Route path="*" element={<Navigate to="/admin" replace />} />
            </Route>
          </Route>
          <Route element={<RequireRole perfil="PROPRIETARIO" />}>
            <Route path="/proprietario">
              <Route index element={<OwnerHome />} />
              <Route path="notificacoes/:id" element={<OwnerNotificationDetail />} />
              <Route path="*" element={<Navigate to="/proprietario" replace />} />
            </Route>
          </Route>
        </Route>
        <Route path="*" element={<RedirectHome />} />
      </Routes>
    </AuthProvider>
  )
}
