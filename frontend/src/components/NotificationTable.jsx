import { formatDate, formatDateTime, statusLabel } from '../lib/notificacao.js'
import StatusBadge from './StatusBadge.jsx'

const TH = 'px-4 py-2 text-left text-sm font-semibold bg-surface border-b border-line'
const TD = 'px-4 py-4 align-top break-words'

// Plain React text only (auto-escaped). Rows are intentionally not interactive in Phase 2.
export default function NotificationTable({ items }) {
  return (
    <div className="hidden overflow-hidden rounded-lg border border-line bg-panel sm:block">
      <table className="w-full">
        <caption className="sr-only">Lista de notificações registradas</caption>
        <thead>
          <tr>
            <th scope="col" className={TH}>Unidade</th>
            <th scope="col" className={TH}>Tipo</th>
            <th scope="col" className={TH}>Data da ocorrência</th>
            <th scope="col" className={TH}>Registrada em</th>
            <th scope="col" className={TH}>Status</th>
          </tr>
        </thead>
        <tbody>
          {items.map((n) => (
            <tr key={n.id} className="border-b border-line last:border-b-0">
              <td className={TD}>{n.unidadeCodigo}</td>
              <td className={TD}>{n.tipoInfracaoNome}</td>
              <td className={TD}>{formatDate(n.dataOcorrencia)}</td>
              <td className={TD}>{formatDateTime(n.dataRegistro)}</td>
              <td className={TD}>
                <StatusBadge status={statusLabel(n.status)} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
