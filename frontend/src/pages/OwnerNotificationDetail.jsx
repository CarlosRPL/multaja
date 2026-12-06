import { useState } from 'react'
import { Link, useParams } from 'react-router'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import ContestacaoBlock from '../components/ContestacaoBlock.jsx'
import EmptyState from '../components/EmptyState.jsx'
import Spinner from '../components/Spinner.jsx'
import StatusBadge from '../components/StatusBadge.jsx'
import TextAreaField from '../components/TextAreaField.jsx'
import { criarContestacao } from '../lib/api.js'
import { formatDate, statusLabel } from '../lib/notificacao.js'
import { useNotificacaoDetalhe } from '../lib/useNotificacaoDetalhe.js'

// Plain React text only (auto-escaped): descricao and the dispute texts are free text.
// This page never computes a date or a permission: it displays prazoLimite and obeys the server fields.
const MSG_TEXTO_EMPTY = 'Informe o texto da contestação.'
const MSG_FALHA_ENVIO = 'Não foi possível enviar a contestação. Tente novamente em instantes.'

export default function OwnerNotificationDetail() {
  const { id } = useParams()
  const { fase, notificacao, contestacao, recarregando, recarregar } = useNotificacaoDetalhe(id)
  const [texto, setTexto] = useState('')
  const [erroTexto, setErroTexto] = useState(null)
  const [enviando, setEnviando] = useState(false)
  const [avisoPagina, setAvisoPagina] = useState(null)
  const [erroCard, setErroCard] = useState(null)

  async function handleSubmit(e) {
    e.preventDefault()
    if (enviando) return
    setAvisoPagina(null)
    setErroCard(null)
    const trimmed = texto.trim()
    if (!trimmed) {
      setErroTexto(MSG_TEXTO_EMPTY)
      document.getElementById('texto-contestacao')?.focus()
      return
    }
    setEnviando(true)
    try {
      await criarContestacao({ notificacaoId: Number(id), texto: trimmed })
      setAvisoPagina({ variant: 'success', texto: 'Contestação enviada. Acompanhe o resultado nesta tela.' })
      setTexto('')
      recarregar({ silent: true })
    } catch {
      setErroCard(MSG_FALHA_ENVIO)
    } finally {
      setEnviando(false)
    }
  }

  const bloqueado = enviando || recarregando

  return (
    <>
      <Link to="/proprietario" className="text-accent hover:underline focus-visible:underline">
        Voltar para minhas notificações
      </Link>
      <h1 className="mt-4 text-xl leading-[1.2] font-semibold">Detalhes da notificação</h1>
      {avisoPagina ? (
        <Alert variant={avisoPagina.variant} className="mt-4">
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
        {fase === 'ok' && notificacao && (
          <div className="flex flex-col gap-4">
            <section className="rounded-lg border border-line bg-panel p-4 sm:p-6">
              <div className="flex items-start justify-between gap-2">
                <h2 className="text-xl leading-[1.2] font-semibold break-words">
                  {notificacao.tipoInfracaoNome}
                </h2>
                <StatusBadge status={statusLabel(notificacao.status)} />
              </div>
              <dl className="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-2 sm:gap-4">
                <div>
                  <dt className="text-sm font-semibold text-ink-muted">Unidade</dt>
                  <dd className="text-base break-words">{notificacao.unidadeCodigo}</dd>
                </div>
                <div>
                  <dt className="text-sm font-semibold text-ink-muted">Data da ocorrência</dt>
                  <dd className="text-base">{formatDate(notificacao.dataOcorrencia)}</dd>
                </div>
                <div className="sm:col-span-2">
                  <dt className="text-sm font-semibold text-ink-muted">Prazo para contestar</dt>
                  <dd className="text-base">até {formatDate(notificacao.prazoLimite)}</dd>
                </div>
                <div className="sm:col-span-2">
                  <dt className="text-sm font-semibold text-ink-muted">Descrição</dt>
                  <dd className="text-base whitespace-pre-wrap break-words">{notificacao.descricao}</dd>
                </div>
              </dl>
            </section>
            {contestacao ? (
              <ContestacaoBlock contestacao={contestacao} perspective="proprietario" />
            ) : notificacao.podeContestar ? (
              <section className="rounded-lg border border-line bg-panel p-4 sm:p-6">
                <h2 className="text-xl leading-[1.2] font-semibold">Sua contestação</h2>
                {erroCard ? <Alert className="mt-4">{erroCard}</Alert> : null}
                <form onSubmit={handleSubmit} noValidate className="mt-4">
                  <TextAreaField
                    id="texto-contestacao"
                    label="Sua contestação"
                    maxLength={2000}
                    counter={texto.length}
                    helper="Você só pode enviar uma contestação por notificação e não poderá editá-la depois."
                    value={texto}
                    onChange={(e) => {
                      setTexto(e.target.value)
                      setErroTexto(null)
                    }}
                    error={erroTexto}
                    disabled={bloqueado}
                  />
                  <div className="mt-4 flex flex-col gap-2 sm:flex-row">
                    <Button type="submit" loading={enviando} disabled={bloqueado} className="w-full sm:w-auto">
                      {enviando ? 'Enviando…' : 'Enviar contestação'}
                    </Button>
                  </div>
                </form>
              </section>
            ) : null}
          </div>
        )}
      </div>
    </>
  )
}
