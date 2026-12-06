import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import Button from '../components/Button.jsx'
import SelectField from '../components/SelectField.jsx'
import Spinner from '../components/Spinner.jsx'
import TextAreaField from '../components/TextAreaField.jsx'
import TextField from '../components/TextField.jsx'
import { criarNotificacao, listarTiposInfracao, listarUnidades } from '../lib/api.js'
import { todayFortaleza } from '../lib/notificacao.js'

export default function NewNotification() {
  const navigate = useNavigate()
  const location = useLocation()
  const from = location.state?.from
  const backTo = typeof from === 'string' && from.startsWith('?') ? '/admin' + from : '/admin'

  const [loading, setLoading] = useState(true)
  const [units, setUnits] = useState([])
  const [types, setTypes] = useState([])
  const [unidade, setUnidade] = useState('')
  const [tipo, setTipo] = useState('')
  const [descricao, setDescricao] = useState('')
  const [dataOcorrencia, setDataOcorrencia] = useState('')
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([listarUnidades(controller.signal), listarTiposInfracao(controller.signal)])
      .then(([u, t]) => {
        setUnits(Array.isArray(u) ? u : [])
        setTypes(Array.isArray(t) ? t : [])
        setLoading(false)
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return
        setLoading(false)
      })
    return () => controller.abort()
  }, [])

  async function handleSubmit(e) {
    e.preventDefault()
    if (submitting) return
    setSubmitting(true)
    try {
      await criarNotificacao({
        unidadeId: Number(unidade),
        tipoInfracaoId: Number(tipo),
        descricao: descricao.trim(),
        dataOcorrencia,
      })
      navigate('/admin', { state: { flash: 'Notificação registrada.' } })
    } catch {
      setSubmitting(false)
    }
  }

  return (
    <>
      <Link to={backTo} className="text-accent hover:underline focus:underline">
        Voltar para notificações
      </Link>
      <h1 className="mt-4 text-xl leading-[1.2] font-semibold">Nova notificação</h1>
      <div className="mt-4 max-w-[600px] rounded-lg border border-line bg-panel p-4 sm:p-6">
        {loading ? (
          <div role="status" className="flex items-center justify-center gap-2 py-8">
            <Spinner />
            <span>Carregando…</span>
          </div>
        ) : (
          <form onSubmit={handleSubmit} noValidate>
            <SelectField id="unidade" label="Unidade" value={unidade} onChange={(e) => setUnidade(e.target.value)}>
              <option value="">Selecione a unidade</option>
              {units.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.codigo}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="tipo"
              label="Tipo de infração"
              className="mt-4"
              value={tipo}
              onChange={(e) => setTipo(e.target.value)}
            >
              <option value="">Selecione o tipo de infração</option>
              {types.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.nome}
                </option>
              ))}
            </SelectField>
            <TextAreaField
              id="descricao"
              label="Descrição"
              className="mt-4"
              maxLength={1000}
              value={descricao}
              onChange={(e) => setDescricao(e.target.value)}
            />
            <TextField
              id="dataOcorrencia"
              label="Data da ocorrência"
              type="date"
              className="mt-4"
              max={todayFortaleza()}
              value={dataOcorrencia}
              onChange={(e) => setDataOcorrencia(e.target.value)}
            />
            <div className="mt-6 flex flex-col gap-2 sm:flex-row">
              <Button type="submit" loading={submitting}>
                {submitting ? 'Registrando…' : 'Registrar notificação'}
              </Button>
              <Button variant="outline" disabled={submitting} onClick={() => navigate(backTo)}>
                Cancelar
              </Button>
            </div>
          </form>
        )}
      </div>
    </>
  )
}
