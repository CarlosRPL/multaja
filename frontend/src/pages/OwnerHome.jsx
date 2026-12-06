import { useEffect, useState } from 'react'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import EmptyState from '../components/EmptyState.jsx'
import OwnerNotificationCard from '../components/OwnerNotificationCard.jsx'
import Spinner from '../components/Spinner.jsx'
import { ApiError, minhasNotificacoes } from '../lib/api.js'

export default function OwnerHome() {
  const [status, setStatus] = useState('loading') // 'loading' | 'error' | 'ok'
  const [notificacoes, setNotificacoes] = useState([])
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    setStatus('loading')
    minhasNotificacoes(controller.signal)
      .then((data) => {
        setNotificacoes(Array.isArray(data) ? data : [])
        setStatus('ok')
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return
        // 401: the global handler clears the session and redirects to /login.
        if (err instanceof ApiError && err.status === 401) return
        setStatus('error')
      })
    return () => controller.abort()
  }, [reloadKey])

  return (
    <>
      <h1 className="text-xl leading-[1.2] font-semibold">Minhas notificações</h1>
      <div className="mt-4">
        {status === 'loading' && (
          <div
            role="status"
            className="flex items-center justify-center gap-2 rounded-lg border border-line bg-panel py-12"
          >
            <Spinner />
            <span>Carregando notificações…</span>
          </div>
        )}
        {status === 'error' && (
          <>
            <Alert>Não foi possível carregar as notificações. Tente novamente.</Alert>
            <Button variant="outline" className="mt-4" onClick={() => setReloadKey((k) => k + 1)}>
              Tentar novamente
            </Button>
          </>
        )}
        {status === 'ok' && notificacoes.length === 0 && (
          <EmptyState
            title="Nenhuma notificação para suas unidades"
            body="Quando uma notificação for registrada para uma das suas unidades, ela aparecerá aqui."
          />
        )}
        {status === 'ok' && notificacoes.length > 0 && (
          <div className="flex flex-col gap-4">
            {notificacoes.map((n) => (
              <OwnerNotificationCard key={n.id} notificacao={n} />
            ))}
          </div>
        )}
      </div>
    </>
  )
}
