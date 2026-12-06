import { disputaStatusLabel, formatDateTime } from '../lib/notificacao.js'
import StatusBadge from './StatusBadge.jsx'

// Plain React text only (auto-escaped): texto is owner-authored and justificativa admin-authored free text,
// shown to the other party. Never inject raw HTML here.
const LABELS = {
  admin: { titulo: 'Contestação', texto: 'Texto do proprietário', justificativa: 'Justificativa' },
  proprietario: {
    titulo: 'Sua contestação',
    texto: 'Texto enviado',
    justificativa: 'Justificativa do administrador',
  },
}

export default function ContestacaoBlock({ contestacao, perspective = 'admin', children }) {
  const labels = LABELS[perspective] ?? LABELS.admin
  const { texto, dataEnvio, status, justificativa, dataAnalise } = contestacao
  const analisada = status === 'ACEITA' || status === 'REJEITADA'
  return (
    <section className="rounded-lg border border-line bg-panel p-4 sm:p-6">
      <div className="flex items-start justify-between gap-2">
        <h2 className="text-xl leading-[1.2] font-semibold break-words">{labels.titulo}</h2>
        <StatusBadge status={disputaStatusLabel(status)} />
      </div>
      <dl className="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-2 sm:gap-4">
        <div className="sm:col-span-2">
          <dt className="text-sm font-semibold text-ink-muted">{labels.texto}</dt>
          <dd className="text-base whitespace-pre-wrap break-words">{texto}</dd>
        </div>
        <div>
          <dt className="text-sm font-semibold text-ink-muted">Enviada em</dt>
          <dd className="text-base">{formatDateTime(dataEnvio)}</dd>
        </div>
        {analisada ? (
          <>
            <div>
              <dt className="text-sm font-semibold text-ink-muted">Analisada em</dt>
              <dd className="text-base">{dataAnalise ? formatDateTime(dataAnalise) : null}</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="text-sm font-semibold text-ink-muted">{labels.justificativa}</dt>
              <dd className="text-base whitespace-pre-wrap break-words">
                {justificativa ? justificativa : <span className="text-ink-muted">Sem justificativa informada.</span>}
              </dd>
            </div>
          </>
        ) : null}
      </dl>
      {children ? <div className="mt-4 border-t border-line pt-4">{children}</div> : null}
    </section>
  )
}
