import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import EmptyState from '../components/EmptyState.jsx'
import NotificationCards from '../components/NotificationCards.jsx'
import NotificationTable from '../components/NotificationTable.jsx'
import SelectField from '../components/SelectField.jsx'
import Spinner from '../components/Spinner.jsx'
import { ApiError, listarNotificacoes, listarUnidades } from '../lib/api.js'
import { STATUS_OPTIONS } from '../lib/notificacao.js'

const STATUS_CODES = ['PENDENTE', 'CONTESTADA', 'ENCERRADA']

export default function AdminNotifications() {
  const navigate = useNavigate()
  const location = useLocation()
  const [searchParams, setSearchParams] = useSearchParams()
  const [flash, setFlash] = useState(() => location.state?.flash ?? null)

  const [units, setUnits] = useState([])
  const [unitsState, setUnitsState] = useState('loading') // 'loading' | 'ok' | 'error'
  const [items, setItems] = useState([])
  const [listState, setListState] = useState('loading') // 'loading' | 'ok' | 'error'
  const [reloadKey, setReloadKey] = useState(0)

  // Capture-and-clear: a refresh must not show the flash again.
  useEffect(() => {
    if (location.state?.flash) {
      navigate(location.pathname + location.search, { replace: true, state: null })
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Units first: the list request waits so an unvalidated unidadeId is never sent.
  useEffect(() => {
    const controller = new AbortController()
    listarUnidades(controller.signal)
      .then((data) => {
        setUnits(Array.isArray(data) ? data : [])
        setUnitsState('ok')
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return
        if (err instanceof ApiError && err.status === 401) return
        setUnitsState('error')
      })
    return () => controller.abort()
  }, [])

  const statusParam = searchParams.get('status') ?? ''
  const unidadeParam = searchParams.get('unidadeId') ?? ''
  const effStatus = STATUS_CODES.includes(statusParam) ? statusParam : ''
  const effUnidade =
    unitsState === 'ok' && units.some((u) => String(u.id) === unidadeParam) ? unidadeParam : ''
  const filterActive = effStatus !== '' || effUnidade !== ''

  useEffect(() => {
    if (unitsState === 'loading') return
    const controller = new AbortController()
    setListState('loading')
    listarNotificacoes({ unidadeId: effUnidade, status: effStatus }, controller.signal)
      .then((data) => {
        setItems(Array.isArray(data) ? data : [])
        setListState('ok')
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return
        // 401: the global handler clears the session and redirects to /login.
        if (err instanceof ApiError && err.status === 401) return
        setListState('error')
      })
    return () => controller.abort()
  }, [effUnidade, effStatus, unitsState, reloadKey])

  function changeFilter(key, value) {
    const next = new URLSearchParams(searchParams)
    if (value) next.set(key, value)
    else next.delete(key)
    setSearchParams(next, { replace: true })
    setFlash(null)
  }

  const count = items.length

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

      <div className="mt-4 rounded-lg border border-line bg-panel p-4">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div>
            <SelectField
              id="filtro-unidade"
              label="Unidade"
              value={effUnidade}
              onChange={(e) => changeFilter('unidadeId', e.target.value)}
            >
              <option value="">Todas as unidades</option>
              {units.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.codigo}
                </option>
              ))}
            </SelectField>
            {unitsState === 'error' ? (
              <p className="mt-1 text-sm font-semibold text-danger-ink">
                Não foi possível carregar as unidades.
              </p>
            ) : null}
          </div>
          <SelectField
            id="filtro-status"
            label="Status"
            value={effStatus}
            onChange={(e) => changeFilter('status', e.target.value)}
          >
            {STATUS_OPTIONS.map(([code, label]) => (
              <option key={code} value={code}>
                {label}
              </option>
            ))}
          </SelectField>
        </div>
        {filterActive ? (
          <Button
            variant="outline"
            className="mt-4 w-full sm:ml-auto sm:flex sm:w-auto"
            onClick={() => setSearchParams({}, { replace: true })}
          >
            Limpar filtros
          </Button>
        ) : null}
      </div>

      {listState === 'ok' ? (
        <p role="status" className="mt-4 text-sm font-semibold text-ink-muted">
          {count === 1 ? '1 notificação' : `${count} notificações`}
        </p>
      ) : null}

      <div className="mt-4">
        {listState === 'loading' && (
          <div
            role="status"
            className="flex items-center justify-center gap-2 rounded-lg border border-line bg-panel py-12"
          >
            <Spinner />
            <span>Carregando notificações…</span>
          </div>
        )}
        {listState === 'error' && (
          <>
            <Alert>Não foi possível carregar as notificações. Tente novamente.</Alert>
            <Button variant="outline" className="mt-4" onClick={() => setReloadKey((k) => k + 1)}>
              Tentar novamente
            </Button>
          </>
        )}
        {listState === 'ok' && count === 0 && !filterActive && (
          <EmptyState
            title="Nenhuma notificação registrada"
            body='Use o botão "Nova notificação" para registrar a primeira infração.'
          />
        )}
        {listState === 'ok' && count === 0 && filterActive && (
          <EmptyState
            title="Nenhuma notificação encontrada"
            body="Nenhum resultado para os filtros selecionados. Altere ou limpe os filtros."
          />
        )}
        {listState === 'ok' && count > 0 && (
          <>
            <NotificationTable items={items} />
            <NotificationCards items={items} />
          </>
        )}
      </div>
    </>
  )
}
