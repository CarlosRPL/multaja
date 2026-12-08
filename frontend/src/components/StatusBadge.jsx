const STYLES = {
  Pendente: 'bg-warn-bg text-warn',
  Contestada: 'bg-info-bg text-link',
  Encerrada: 'bg-neutral-bg text-ink-muted',
  'Aguardando análise': 'bg-warn-bg text-warn',
  Aceita: 'bg-success-bg text-accent',
  Rejeitada: 'bg-danger-bg text-danger',
}

// Unknown statuses fall back to the neutral Encerrada pair. The label is always rendered.
export default function StatusBadge({ status }) {
  return (
    <span className={`inline-block rounded-md px-2 py-1 text-sm font-semibold ${STYLES[status] ?? STYLES.Encerrada}`}>
      {status}
    </span>
  )
}
