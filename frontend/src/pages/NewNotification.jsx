import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import SelectField from '../components/SelectField.jsx'
import Spinner from '../components/Spinner.jsx'
import TextAreaField from '../components/TextAreaField.jsx'
import TextField from '../components/TextField.jsx'
import { ApiError, criarNotificacao, listarTiposInfracao, listarUnidades } from '../lib/api.js'
import { todayFortaleza } from '../lib/notificacao.js'

const MSG_UNIDADE = 'Selecione a unidade.'
const MSG_TIPO = 'Selecione o tipo de infração.'
const MSG_DESCRICAO_EMPTY = 'Informe a descrição da notificação.'
const MSG_DESCRICAO_MAX = 'A descrição deve ter no máximo 1000 caracteres.'
const MSG_DATA_EMPTY = 'Informe a data da ocorrência.'
const MSG_DATA_FUTURE = 'A data da ocorrência não pode ser futura.'
const MSG_503 = 'Serviço de usuários indisponível, tente novamente.'
const MSG_400 = 'Revise os campos e tente novamente.'
const MSG_GENERIC = 'Não foi possível registrar a notificação. Tente novamente em instantes.'
const MSG_LOOKUP =
  'Não foi possível carregar unidades e tipos de infração. Recarregue a página e tente novamente.'

function validate({ unidade, tipo, descricao, dataOcorrencia }) {
  const errors = {}
  if (!unidade) errors.unidade = MSG_UNIDADE
  if (!tipo) errors.tipo = MSG_TIPO
  if (!descricao.trim()) errors.descricao = MSG_DESCRICAO_EMPTY
  else if (descricao.length > 1000) errors.descricao = MSG_DESCRICAO_MAX
  if (!dataOcorrencia) errors.dataOcorrencia = MSG_DATA_EMPTY
  else if (dataOcorrencia > todayFortaleza()) errors.dataOcorrencia = MSG_DATA_FUTURE
  return errors
}

function messageFor(err) {
  if (!(err instanceof ApiError)) return MSG_GENERIC
  if (err.status === 401) return null // the global handler redirects to /login
  if (err.status === 503) return typeof err.body?.message === 'string' ? err.body.message : MSG_503
  if (err.status === 400) return typeof err.body?.message === 'string' ? err.body.message : MSG_400
  return MSG_GENERIC
}

export default function NewNotification() {
  const navigate = useNavigate()
  const location = useLocation()
  const from = location.state?.from
  const backTo = typeof from === 'string' && from.startsWith('?') ? '/admin' + from : '/admin'

  const unidadeRef = useRef(null)
  const tipoRef = useRef(null)
  const descricaoRef = useRef(null)
  const dataRef = useRef(null)

  const [loading, setLoading] = useState(true)
  const [lookupFailed, setLookupFailed] = useState(false)
  const [units, setUnits] = useState([])
  const [types, setTypes] = useState([])
  const [unidade, setUnidade] = useState('')
  const [tipo, setTipo] = useState('')
  const [descricao, setDescricao] = useState('')
  const [dataOcorrencia, setDataOcorrencia] = useState('')
  const [fieldErrors, setFieldErrors] = useState({})
  const [alertMessage, setAlertMessage] = useState(null)
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([listarUnidades(controller.signal), listarTiposInfracao(controller.signal)])
      .then(([u, t]) => {
        setUnits(u)
        setTypes(t)
        // Nothing can be registered without units and types: surface the lookup alert instead of an empty select.
        if (u.length === 0 || t.length === 0) setLookupFailed(true)
        setLoading(false)
      })
      .catch((err) => {
        if (err?.name === 'AbortError') return
        // 401: the global handler clears the session and redirects to /login.
        if (!(err instanceof ApiError && err.status === 401)) setLookupFailed(true)
        setLoading(false)
      })
    return () => controller.abort()
  }, [])

  function clearError(key) {
    setFieldErrors((prev) => (prev[key] ? { ...prev, [key]: undefined } : prev))
  }

  async function handleSubmit(e) {
    e.preventDefault()
    if (submitting) return
    setAlertMessage(null)

    const errors = validate({ unidade, tipo, descricao, dataOcorrencia })
    setFieldErrors(errors)
    if (errors.unidade) return unidadeRef.current?.focus()
    if (errors.tipo) return tipoRef.current?.focus()
    if (errors.descricao) return descricaoRef.current?.focus()
    if (errors.dataOcorrencia) return dataRef.current?.focus()

    setSubmitting(true)
    try {
      await criarNotificacao({
        unidadeId: Number(unidade),
        tipoInfracaoId: Number(tipo),
        descricao: descricao.trim(),
        dataOcorrencia,
      })
      navigate('/admin', { state: { flash: 'Notificação registrada.' } })
    } catch (err) {
      const message = messageFor(err)
      if (message) setAlertMessage(message)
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
          <>
            {lookupFailed ? <Alert className="mb-4">{MSG_LOOKUP}</Alert> : null}
            {alertMessage ? <Alert className="mb-4">{alertMessage}</Alert> : null}
            <form onSubmit={handleSubmit} noValidate>
              <SelectField
                id="unidade"
                ref={unidadeRef}
                label="Unidade"
                value={unidade}
                onChange={(e) => {
                  setUnidade(e.target.value)
                  clearError('unidade')
                }}
                error={fieldErrors.unidade}
                disabled={submitting}
              >
                <option value="">Selecione a unidade</option>
                {units.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.codigo}
                  </option>
                ))}
              </SelectField>
              <SelectField
                id="tipo"
                ref={tipoRef}
                label="Tipo de infração"
                className="mt-4"
                value={tipo}
                onChange={(e) => {
                  setTipo(e.target.value)
                  clearError('tipo')
                }}
                error={fieldErrors.tipo}
                disabled={submitting}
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
                ref={descricaoRef}
                label="Descrição"
                className="mt-4"
                maxLength={1000}
                counter={descricao.length}
                value={descricao}
                onChange={(e) => {
                  setDescricao(e.target.value)
                  clearError('descricao')
                }}
                error={fieldErrors.descricao}
                disabled={submitting}
              />
              <TextField
                id="dataOcorrencia"
                ref={dataRef}
                label="Data da ocorrência"
                type="date"
                className="mt-4"
                max={todayFortaleza()}
                value={dataOcorrencia}
                onChange={(e) => {
                  setDataOcorrencia(e.target.value)
                  clearError('dataOcorrencia')
                }}
                error={fieldErrors.dataOcorrencia}
                disabled={submitting}
              />
              <div className="mt-6 flex flex-col gap-2 sm:flex-row">
                <Button type="submit" loading={submitting} disabled={lookupFailed}>
                  {submitting ? 'Registrando…' : 'Registrar notificação'}
                </Button>
                <Button variant="outline" disabled={submitting} onClick={() => navigate(backTo)}>
                  Cancelar
                </Button>
              </div>
            </form>
          </>
        )}
      </div>
    </>
  )
}
