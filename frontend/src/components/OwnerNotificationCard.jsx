import { Link } from 'react-router'
import { formatDate, statusLabel } from '../lib/notificacao.js'
import StatusBadge from './StatusBadge.jsx'

// Plain React text only (auto-escaped): descricao is admin-authored free text shown to owners.
export default function OwnerNotificationCard({ notificacao }) {
  const { id, tipoInfracaoNome, status, unidadeCodigo, dataOcorrencia, descricao } = notificacao
  return (
    <article className="relative rounded-lg border border-line bg-panel p-4 hover:bg-panel-hover has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-link sm:p-6">
      <div className="flex items-start justify-between gap-2">
        <h2 className="text-xl leading-[1.2] font-semibold break-words">
          <Link
            to={`/proprietario/notificacoes/${id}`}
            className="after:absolute after:inset-0 focus-visible:outline-none"
          >
            {tipoInfracaoNome}
            <span className="sr-only"> (abrir detalhes da notificação)</span>
          </Link>
        </h2>
        <StatusBadge status={statusLabel(status)} />
      </div>
      <dl className="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-2 sm:gap-4">
        <div>
          <dt className="text-sm font-semibold text-ink-muted">Unidade</dt>
          <dd className="text-base break-words">{unidadeCodigo}</dd>
        </div>
        <div>
          <dt className="text-sm font-semibold text-ink-muted">Data da ocorrência</dt>
          <dd className="text-base">{formatDate(dataOcorrencia)}</dd>
        </div>
        <div className="sm:col-span-2">
          <dt className="text-sm font-semibold text-ink-muted">Descrição</dt>
          <dd className="text-base whitespace-pre-wrap break-words">{descricao}</dd>
        </div>
      </dl>
    </article>
  )
}
