import { Link, useLocation, useNavigate } from 'react-router'
import { formatDate, formatDateTime, statusLabel } from '../lib/notificacao.js'
import OpenDisputeFlag from './OpenDisputeFlag.jsx'
import StatusBadge from './StatusBadge.jsx'

const TH = 'px-4 py-2 text-left text-sm font-semibold uppercase tracking-wider bg-inset text-ink-muted border-b border-line'
const TD = 'px-4 py-4 align-top break-words'

// Plain React text only (auto-escaped). The Unidade link is the keyboard/screen-reader path to the detail;
// the row click is a mouse convenience that skips clicks already inside the link (no double history entry).
export default function NotificationTable({ items }) {
  const location = useLocation()
  const navigate = useNavigate()
  const open = (id) => navigate(`/admin/notificacoes/${id}`, { state: { from: location.search } })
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
            <tr
              key={n.id}
              className="cursor-pointer border-b border-line last:border-b-0 hover:bg-panel-hover"
              onClick={(e) => {
                if (e.target.closest('a')) return
                open(n.id)
              }}
            >
              <td className={TD}>
                <Link
                  to={`/admin/notificacoes/${n.id}`}
                  state={{ from: location.search }}
                  className="font-semibold text-ink hover:underline focus-visible:underline"
                >
                  {n.unidadeCodigo}
                  <span className="sr-only"> (abrir detalhes da notificação)</span>
                </Link>
              </td>
              <td className={TD}>{n.tipoInfracaoNome}</td>
              <td className={TD}>{formatDate(n.dataOcorrencia)}</td>
              <td className={TD}>{formatDateTime(n.dataRegistro)}</td>
              <td className={TD}>
                <div className="flex flex-col items-start gap-1">
                  <StatusBadge status={statusLabel(n.status)} />
                  {n.contestacaoEmAberto ? <OpenDisputeFlag /> : null}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
