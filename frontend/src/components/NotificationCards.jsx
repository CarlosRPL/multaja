import { formatDate, formatDateTime, statusLabel } from '../lib/notificacao.js'
import OpenDisputeFlag from './OpenDisputeFlag.jsx'
import StatusBadge from './StatusBadge.jsx'

// Plain React text only (auto-escaped). Cards are intentionally not interactive in Phase 2.
export default function NotificationCards({ items }) {
  return (
    <div className="flex flex-col gap-4 sm:hidden">
      {items.map((n) => (
        <article key={n.id} className="rounded-lg border border-line bg-panel p-4">
          <div className="flex items-start justify-between gap-2">
            <h2 className="text-xl leading-[1.2] font-semibold break-words">{n.unidadeCodigo}</h2>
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
