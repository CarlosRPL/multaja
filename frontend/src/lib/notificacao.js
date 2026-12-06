// Pure presentation helpers for notifications (no React). The API returns codes and ISO values;
// labels and pt-BR formatting live here only.

export const STATUS_LABEL = {
  PENDENTE: 'Pendente',
  CONTESTADA: 'Contestada',
  ENCERRADA: 'Encerrada',
}

export const statusLabel = (code) => STATUS_LABEL[code] ?? code

export const STATUS_OPTIONS = [
  ['', 'Todos'],
  ['PENDENTE', 'Pendente'],
  ['CONTESTADA', 'Contestada'],
  ['ENCERRADA', 'Encerrada'],
]

// yyyy-MM-dd plain date -> dd/MM/yyyy by string split. Never parse a plain date with the Date constructor: timezone day shift.
export const formatDate = (iso) => {
  const [y, m, d] = String(iso).split('-')
  return `${d}/${m}/${y}`
}

// ISO instant -> dd/MM/yyyy HH:mm in America/Fortaleza. Composed from parts because
// dateStyle/timeStyle would insert a comma.
export function formatDateTime(isoInstant) {
  const p = Object.fromEntries(
    new Intl.DateTimeFormat('pt-BR', {
      timeZone: 'America/Fortaleza',
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    })
      .formatToParts(new Date(isoInstant))
      .map((x) => [x.type, x.value]),
  )
  return `${p.day}/${p.month}/${p.year} ${p.hour}:${p.minute}`
}

// Today as yyyy-MM-dd in America/Fortaleza (en-CA formats as ISO date).
export const todayFortaleza = () =>
  new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Fortaleza' }).format(new Date())

export const DISPUTA_LABEL = {
  AGUARDANDO_ANALISE: 'Aguardando análise',
  ACEITA: 'Aceita',
  REJEITADA: 'Rejeitada',
}

export const disputaStatusLabel = (code) => DISPUTA_LABEL[code] ?? code

// Why the owner cannot dispute, from the server's motivoBloqueio. The browser never recomputes the deadline.
export function motivoBloqueioTexto(motivo, prazoLimite) {
  if (motivo === 'PRAZO_ENCERRADO') return `Prazo encerrado em ${formatDate(prazoLimite)}`
  if (motivo === 'JA_CONTESTADA') return 'Esta notificação já foi contestada'
  if (motivo === 'ENCERRADA') return 'Notificação encerrada'
  return 'Não é possível contestar esta notificação'
}
