import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import NotificationTable from '../components/NotificationTable.jsx'
import { listarNotificacoes } from '../lib/api.js'

export default function AdminNotifications() {
  const navigate = useNavigate()
  const location = useLocation()
  const [flash, setFlash] = useState(() => location.state?.flash ?? null)
  const [items, setItems] = useState([])

  // Capture-and-clear: a refresh must not show the flash again.
  useEffect(() => {
    if (location.state?.flash) {
      navigate(location.pathname + location.search, { replace: true, state: null })
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    listarNotificacoes({}, controller.signal)
      .then((data) => setItems(Array.isArray(data) ? data : []))
      .catch(() => {})
    return () => controller.abort()
  }, [])

  return (
    <>
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <h1 className="text-xl leading-[1.2] font-semibold">Notificações</h1>
        <Button
          className="w-full sm:w-auto"
          onClick={() => navigate('/admin/notificacoes/nova', { state: { from: location.search } })}
        >
          Nova notificação
        </Button>
      </div>
      {flash ? (
        <Alert variant="success" className="mt-4">
          {flash}
        </Alert>
      ) : null}
      <div className="mt-4">
        <NotificationTable items={items} />
      </div>
    </>
  )
}
