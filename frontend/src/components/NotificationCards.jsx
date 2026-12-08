import { Link, useLocation } from 'react-router'
import { formatDate, formatDateTime, statusLabel } from '../lib/notificacao.js'
import OpenDisputeFlag from './OpenDisputeFlag.jsx'
import StatusBadge from './StatusBadge.jsx'

// Plain React text only (auto-escaped). The title is a stretched link, so the whole card is the tap target.
export default function NotificationCards({ items }) {
  const location = useLocation()
  return (
    <div className="flex flex-col gap-4 sm:hidden">
      {items.map((n) => (
        <article
          key={n.id}
          className="relative rounded-lg border border-line bg-panel p-4 hover:bg-panel-hover has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-link"
        >
          <div className="flex items-start justify-between gap-2">
            <h2 className="text-xl leading-[1.2] font-semibold break-words">
              <Link
                to={`/admin/notificacoes/${n.id}`}
                state={{ from: location.search }}
                className="after:absolute after:inset-0 focus-visible:outline-none"
              >
                {n.unidadeCodigo}
                <span className="sr-only"> (abrir detalhes da notificação)</span>
              </Link>
            </h2>
            <StatusBadge status={statusLabel(n.status)} />
          </div>
          {n.contestacaoEmAberto ? (
            <div className="mt-2">
              <OpenDisputeFlag />
            </div>
          ) : null}
          <dl className="mt-2 grid gap-2">
            <div>
              <dt className="text-sm font-semibold text-ink-muted">Tipo</dt>
              <dd className="text-base break-words">{n.tipoInfracaoNome}</dd>
            </div>
            <div>
              <dt className="text-sm font-semibold text-ink-muted">Data da ocorrência</dt>
              <dd className="text-base">{formatDate(n.dataOcorrencia)}</dd>
            </div>
            <div>
              <dt className="text-sm font-semibold text-ink-muted">Registrada em</dt>
              <dd className="text-base">{formatDateTime(n.dataRegistro)}</dd>
            </div>
          </dl>
        </article>
      ))}
    </div>
  )
}
