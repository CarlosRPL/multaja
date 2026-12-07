import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import ContestacaoBlock from '../components/ContestacaoBlock.jsx'
import EmptyState from '../components/EmptyState.jsx'
import Spinner from '../components/Spinner.jsx'
import StatusBadge from '../components/StatusBadge.jsx'
import TextAreaField from '../components/TextAreaField.jsx'
import { ApiError, aceitarContestacao, rejeitarContestacao } from '../lib/api.js'
import { formatDate, formatDateTime, statusLabel } from '../lib/notificacao.js'
import { useNotificacaoDetalhe } from '../lib/useNotificacaoDetalhe.js'

// Plain React text only (auto-escaped): descricao, the dispute text and the justification are free text.
// This page never computes a date or a permission: the server decides, the page displays.
const MSG_JUST_EMPTY = 'Informe a justificativa da rejeição.'
const MSG_JUST_MAX = 'A justificativa deve ter no máximo 1000 caracteres.'
const MSG_409 = 'Esta contestação já foi analisada.'
const MSG_503 = 'Serviço de notificações indisponível, tente novamente.'
const MSG_400 = 'Revise a justificativa e tente novamente.'
const MSG_GENERIC = 'Não foi possível concluir a ação. Tente novamente em instantes.'

const serverMessage = (err) => (typeof err.body?.message === 'string' ? err.body.message : null)

const PAINEL = {
  aceitar: {
    frase: 'Ao aceitar, a notificação será encerrada e o proprietário verá o resultado. Esta ação não pode ser desfeita.',
    campoId: 'justificativa-aceite',
    campoLabel: 'Justificativa (opcional)',
    confirmar: 'Confirmar aceitação',
    carregando: 'Aceitando…',
    sucesso: 'Contestação aceita. A notificação foi encerrada.',
  },
  rejeitar: {
    frase:
      'Ao rejeitar, a notificação será encerrada e o proprietário verá a justificativa. Esta ação não pode ser desfeita.',
    campoId: 'justificativa-rejeicao',
    campoLabel: 'Justificativa da rejeição',
    confirmar: 'Confirmar rejeição',
    carregando: 'Rejeitando…',
    sucesso: 'Contestação rejeitada. A notificação foi encerrada.',
  },
}

export default function AdminNotificationDetail() {
  const { id } = useParams()
  const location = useLocation()
  const from = location.state?.from
  const backTo = typeof from === 'string' && from.startsWith('?') ? `/admin${from}` : '/admin'

  const { fase, notificacao, contestacao, contestacaoErro, recarregando, recarregar, recarregarContestacao } =
    useNotificacaoDetalhe(id)

  const [painel, setPainel] = useState(null) // null | 'aceitar' | 'rejeitar'
  const [justificativa, setJustificativa] = useState('')
  const [erroCampo, setErroCampo] = useState(null)
  const [erroPainel, setErroPainel] = useState(null)
  const [enviando, setEnviando] = useState(false)
  const [avisoPagina, setAvisoPagina] = useState(null) // { variant, texto }

  const aceitarBtnRef = useRef(null)
  const rejeitarBtnRef = useRef(null)
  const campoRef = useRef(null)
  const confirmarRef = useRef(null)
  const avisoRef = useRef(null)
  const devolverFocoRef = useRef(null) // opening button to refocus after Cancelar

  // The panel buttons are replaced by the reload: move focus to the new page message.
  useEffect(() => {
    if (avisoPagina) avisoRef.current?.focus()
  }, [avisoPagina])

  // Opening a panel focuses its textarea; Cancelar returns focus to the button that opened it.
  useEffect(() => {
    if (painel) campoRef.current?.focus()
    else if (devolverFocoRef.current) {
      devolverFocoRef.current.current?.focus()
      devolverFocoRef.current = null
    }
  }, [painel])

  // After a recoverable failure (503, 400, generic) the re-enabled confirm button keeps focus.
  useEffect(() => {
    if (erroPainel && !enviando) confirmarRef.current?.focus()
  }, [erroPainel, enviando])

  function abrir(tipo) {
    setAvisoPagina(null)
    setJustificativa('')
    setErroCampo(null)
    setErroPainel(null)
    setPainel(tipo)
  }

  function cancelar() {
    if (enviando) return
    devolverFocoRef.current = painel === 'aceitar' ? aceitarBtnRef : rejeitarBtnRef
    setPainel(null)
    setJustificativa('')
    setErroCampo(null)
    setErroPainel(null)
  }

  async function confirmar(e) {
    e.preventDefault()
    if (enviando || !painel || !contestacao) return
    const tipo = painel
    setErroPainel(null)
    const trimmed = justificativa.trim()
    if (tipo === 'rejeitar' && !trimmed) {
      setErroCampo(MSG_JUST_EMPTY)
      campoRef.current?.focus()
      return
    }
    if (justificativa.length > 1000) {
      setErroCampo(MSG_JUST_MAX)
      campoRef.current?.focus()
      return
    }
    setErroCampo(null)
    setEnviando(true)
    try {
      if (tipo === 'aceitar') await aceitarContestacao(contestacao.id, { justificativa: trimmed || null })
      else await rejeitarContestacao(contestacao.id, { justificativa: trimmed })
      setPainel(null)
      setAvisoPagina({ variant: 'success', texto: PAINEL[tipo].sucesso })
      recarregar({ silent: true })
    } catch (err) {
      if (err?.name === 'AbortError') return
      if (!(err instanceof ApiError)) {
        setErroPainel(MSG_GENERIC)
      } else if (err.status === 401) {
        // The global handler clears the session and redirects to /login.
      } else if (err.status === 409) {
        setPainel(null)
        setAvisoPagina({ variant: 'info', texto: serverMessage(err) ?? MSG_409 })
        recarregar({ silent: true })
      } else if (err.status === 503) {
        setErroPainel(serverMessage(err) ?? MSG_503)
      } else if (err.status === 400) {
        setErroPainel(serverMessage(err) ?? MSG_400)
      } else {
        setErroPainel(MSG_GENERIC)
      }
    } finally {
      setEnviando(false)
    }
  }

  const bloqueado = enviando || recarregando
  const config = painel ? PAINEL[painel] : null

  const acoes =
    contestacao?.status === 'AGUARDANDO_ANALISE' ? (
      config ? (
        <form
          onSubmit={confirmar}
          noValidate
          className="flex flex-col gap-4 rounded-md border border-line bg-surface p-4"
        >
          <p className="text-base">{config.frase}</p>
          {erroPainel ? <Alert>{erroPainel}</Alert> : null}
          <TextAreaField
            id={config.campoId}
            ref={campoRef}
            label={config.campoLabel}
            maxLength={1000}
            counter={justificativa.length}
            value={justificativa}
            onChange={(e) => {
              setJustificativa(e.target.value)
              setErroCampo(null)
            }}
            error={erroCampo}
            disabled={bloqueado}
          />
          <div className="flex flex-col gap-2 sm:flex-row">
            <Button
              type="submit"
              ref={confirmarRef}
              loading={enviando}
              disabled={bloqueado}
              className="w-full sm:w-auto"
            >
              {enviando ? config.carregando : config.confirmar}
            </Button>
            <Button variant="outline" disabled={bloqueado} onClick={cancelar} className="w-full sm:w-auto">
              Cancelar
            </Button>
          </div>
        </form>
      ) : (
        <div className="flex flex-col gap-2 sm:flex-row">
          <Button
            variant="outline"
            ref={aceitarBtnRef}
            disabled={bloqueado}
            className="w-full sm:w-auto"
            onClick={() => abrir('aceitar')}
          >
            Aceitar contestação
          </Button>
          <Button
            variant="outline"
            ref={rejeitarBtnRef}
            disabled={bloqueado}
            className="w-full sm:w-auto"
            onClick={() => abrir('rejeitar')}
          >
            Rejeitar contestação
          </Button>
        </div>
      )
    ) : null

  return (
    <>
      <Link to={backTo} className="text-accent hover:underline focus-visible:underline">
        Voltar para notificações
      </Link>
      <h1 className="mt-4 text-xl leading-[1.2] font-semibold">Detalhes da notificação</h1>
      {avisoPagina ? (
        <Alert variant={avisoPagina.variant} className="mt-4" tabIndex={-1} ref={avisoRef}>
          {avisoPagina.texto}
        </Alert>
      ) : null}
      <div className="mt-4">
        {fase === 'loading' && (
          <div
            role="status"
            className="flex items-center justify-center gap-2 rounded-lg border border-line bg-panel py-12"
          >
            <Spinner />
            <span>Carregando notificação…</span>
          </div>
        )}
        {fase === 'notfound' && (
          <EmptyState
            title="Notificação não encontrada"
            body="Verifique o endereço ou volte para a lista de notificações."
          />
        )}
        {fase === 'error' && (
          <>
            <Alert>Não foi possível carregar a notificação. Tente novamente.</Alert>
            <Button variant="outline" className="mt-4" onClick={() => recarregar()}>
              Tentar novamente
            </Button>
          </>
        )}
        {fase === 'ok' && notificacao && (
          <div className="flex flex-col gap-4">
            <section className="rounded-lg border border-line bg-panel p-4 sm:p-6">
              <div className="flex items-start justify-between gap-2">
                <h2 className="text-xl leading-[1.2] font-semibold break-words">Dados da notificação</h2>
                <StatusBadge status={statusLabel(notificacao.status)} />
              </div>
              <dl className="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-2 sm:gap-4">
                <div>
                  <dt className="text-sm font-semibold text-ink-muted">Unidade</dt>
                  <dd className="text-base break-words">{notificacao.unidadeCodigo}</dd>
                </div>
                <div>
                  <dt className="text-sm font-semibold text-ink-muted">Tipo</dt>
                  <dd className="text-base break-words">{notificacao.tipoInfracaoNome}</dd>
                </div>
                <div>
                  <dt className="text-sm font-semibold text-ink-muted">Data da ocorrência</dt>
                  <dd className="text-base">{formatDate(notificacao.dataOcorrencia)}</dd>
                </div>
                <div>
                  <dt className="text-sm font-semibold text-ink-muted">Registrada em</dt>
                  <dd className="text-base">{formatDateTime(notificacao.dataRegistro)}</dd>
                </div>
                <div className="sm:col-span-2">
                  <dt className="text-sm font-semibold text-ink-muted">Descrição</dt>
                  <dd className="text-base whitespace-pre-wrap break-words">{notificacao.descricao}</dd>
                </div>
              </dl>
            </section>

            {contestacaoErro ? (
              <section className="rounded-lg border border-line bg-panel p-4 sm:p-6">
                <h2 className="text-xl leading-[1.2] font-semibold">Contestação</h2>
                <Alert className="mt-4">Não foi possível carregar a contestação. Tente novamente.</Alert>
                <Button
                  variant="outline"
                  className="mt-4 w-full sm:w-auto"
                  loading={recarregando}
                  onClick={() => recarregarContestacao()}
                >
                  Tentar novamente
                </Button>
              </section>
            ) : contestacao ? (
              <ContestacaoBlock contestacao={contestacao} perspective="admin">
                {acoes}
              </ContestacaoBlock>
            ) : (
              <section className="rounded-lg border border-line bg-panel p-4 sm:p-6">
                <h2 className="text-xl leading-[1.2] font-semibold">Contestação</h2>
                <p className="mt-4 text-ink-muted">Nenhuma contestação registrada.</p>
              </section>
            )}
          </div>
        )}
      </div>
    </>
  )
}
