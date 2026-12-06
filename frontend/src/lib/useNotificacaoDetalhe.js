import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError, idValido, obterContestacaoPorNotificacao, obterNotificacao } from './api.js'

const isAbort = (err) => err?.name === 'AbortError'
const is401 = (err) => err instanceof ApiError && err.status === 401

// Shared loader of both detail pages: the notification and its dispute are two parallel reads
// (one per service), aggregated here. fase: 'loading' | 'ok' | 'notfound' | 'error'.
export function useNotificacaoDetalhe(id) {
  const valido = idValido(id)
  const [fase, setFase] = useState(valido ? 'loading' : 'notfound')
  const [notificacao, setNotificacao] = useState(null)
  const [contestacao, setContestacao] = useState(null)
  const [contestacaoErro, setContestacaoErro] = useState(false)
  const [recarregando, setRecarregando] = useState(false)
  const [reloadKey, setReloadKey] = useState(0)
  const silentRef = useRef(false)
  const controllerRef = useRef(null)

  useEffect(() => {
    if (!valido) {
      setFase('notfound')
      setNotificacao(null)
      setContestacao(null)
      setContestacaoErro(false)
      setRecarregando(false)
      return undefined
    }
    const silent = silentRef.current
    silentRef.current = false
    const controller = new AbortController()
    controllerRef.current = controller
    const { signal } = controller
    if (silent) setRecarregando(true)
    else {
      setFase('loading')
      setNotificacao(null)
      setContestacao(null)
      setContestacaoErro(false)
    }
    Promise.allSettled([obterNotificacao(id, signal), obterContestacaoPorNotificacao(id, signal)]).then(
      ([n, c]) => {
        if (signal.aborted) return
        setRecarregando(false)
        if (n.status === 'rejected') {
          const err = n.reason
          if (isAbort(err) || is401(err)) return
          if (err instanceof ApiError && (err.status === 404 || err.status === 400)) setFase('notfound')
          else setFase('error')
          return
        }
        setNotificacao(n.value)
        if (c.status === 'fulfilled') {
          setContestacao(c.value)
          setContestacaoErro(false)
        } else if (!isAbort(c.reason) && !is401(c.reason)) {
          setContestacao(null)
          setContestacaoErro(true)
        }
        setFase('ok')
      },
    )
    return () => controller.abort()
  }, [id, valido, reloadKey])

  const recarregar = useCallback(({ silent = false } = {}) => {
    silentRef.current = silent
    setReloadKey((k) => k + 1)
  }, [])

  // Dispute-only retry, for the partial state where the notification loaded and the dispute read failed.
  const recarregarContestacao = useCallback(() => {
    const signal = controllerRef.current?.signal
    setRecarregando(true)
    obterContestacaoPorNotificacao(id, signal).then(
      (value) => {
        if (signal?.aborted) return
        setRecarregando(false)
        setContestacao(value)
        setContestacaoErro(false)
      },
      (err) => {
        if (signal?.aborted || isAbort(err)) return
        setRecarregando(false)
        if (!is401(err)) setContestacaoErro(true)
      },
    )
  }, [id])

  return { fase, notificacao, contestacao, contestacaoErro, recarregando, recarregar, recarregarContestacao }
}
