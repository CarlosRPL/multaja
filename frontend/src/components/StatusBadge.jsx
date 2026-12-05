const STYLES = {
  Pendente: ['#FEF3C7', '#92400E'],
  Contestada: ['#E0F2FE', '#075985'],
  Encerrada: ['#E2E8F0', '#334155'],
  'Aguardando análise': ['#FFEDD5', '#9A3412'],
  Aceita: ['#DCFCE7', '#166534'],
  Rejeitada: ['#FEE2E2', '#991B1B'],
}

// Unknown statuses fall back to the neutral Encerrada pair. The label is always rendered.
export default function StatusBadge({ status }) {
  const [bg, fg] = STYLES[status] ?? STYLES.Encerrada
  return (
    <span
      className="inline-block rounded-full px-2 py-1 text-sm font-semibold"
      style={{ backgroundColor: bg, color: fg }}
    >
      {status}
    </span>
  )
}
