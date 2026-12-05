import { useRef, useState } from 'react'
import { Navigate, useLocation } from 'react-router'
import Alert from '../components/Alert.jsx'
import Button from '../components/Button.jsx'
import TextField from '../components/TextField.jsx'
import { ApiError, login } from '../lib/api.js'
import { useAuth } from '../auth/AuthContext.jsx'
import { homeFor } from '../lib/session.js'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const MSG_EMAIL_EMPTY = 'Informe seu e-mail.'
const MSG_EMAIL_INVALID = 'Informe um e-mail válido.'
const MSG_SENHA_EMPTY = 'Informe sua senha.'
const MSG_401 = 'E-mail ou senha incorretos. Verifique os dados e tente novamente.'
const MSG_NETWORK = 'Não foi possível conectar ao servidor. Tente novamente em instantes.'
const MSG_UNEXPECTED = 'Algo deu errado. Recarregue a página e tente novamente.'

function validate(email, senha) {
  const errors = {}
  if (!email) errors.email = MSG_EMAIL_EMPTY
  else if (!EMAIL_RE.test(email)) errors.email = MSG_EMAIL_INVALID
  if (!senha) errors.senha = MSG_SENHA_EMPTY
  return errors
}

function messageFor(err) {
  if (!(err instanceof ApiError)) return MSG_UNEXPECTED
  if (err.status === 401) return MSG_401
  if (err.status === 0 || err.status >= 500) return MSG_NETWORK
  return MSG_UNEXPECTED
}

export default function Login() {
  const { session, signIn } = useAuth()
  const location = useLocation()
  const [showExpired, setShowExpired] = useState(Boolean(location.state?.expired))
  const emailRef = useRef(null)
  const senhaRef = useRef(null)
  const [email, setEmail] = useState('')
  const [senha, setSenha] = useState('')
  const [fieldErrors, setFieldErrors] = useState({})
  const [alertMessage, setAlertMessage] = useState(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e) {
    e.preventDefault()
    if (submitting) return
    setAlertMessage(null)
    setShowExpired(false)

    const trimmedEmail = email.trim()
    const errors = validate(trimmedEmail, senha)
    setFieldErrors(errors)
    if (errors.email) {
      emailRef.current?.focus()
      return
    }
    if (errors.senha) {
      senhaRef.current?.focus()
      return
    }

    setSubmitting(true)
    try {
      const { token, usuario } = await login(trimmedEmail, senha)
      signIn({ token, usuario })
    } catch (err) {
      setAlertMessage(messageFor(err))
      setSubmitting(false)
      if (err instanceof ApiError && err.status === 401) {
        setSenha('')
        // The field is re-enabled after this state update; focus on the next tick.
        setTimeout(() => senhaRef.current?.focus(), 0)
      }
    }
  }

  if (session) return <Navigate to={homeFor(session.usuario.perfil)} replace />

  return (
    <main className="flex min-h-screen justify-center pt-16 sm:items-center sm:pt-0">
      <div className="h-fit w-[calc(100%-32px)] max-w-[400px] rounded-lg border border-line bg-panel p-6 shadow-sm">
        <h1 className="text-[28px] leading-[1.2] font-semibold">MultaJá</h1>
        <p className="text-ink-muted">Acesse sua conta para continuar</p>
        {showExpired ? (
          <Alert variant="info" className="mt-4">
            Sua sessão expirou. Entre novamente.
          </Alert>
        ) : null}
        {alertMessage ? <Alert className="mt-4">{alertMessage}</Alert> : null}
        <form onSubmit={handleSubmit} noValidate className="mt-6">
          <TextField
            id="email"
            ref={emailRef}
            label="E-mail"
            type="email"
            autoComplete="username"
            inputMode="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            error={fieldErrors.email}
            disabled={submitting}
          />
          <TextField
            id="senha"
            ref={senhaRef}
            label="Senha"
            type="password"
            autoComplete="current-password"
            className="mt-4"
            value={senha}
            onChange={(e) => setSenha(e.target.value)}
            error={fieldErrors.senha}
            disabled={submitting}
          />
          <Button type="submit" className="mt-6 w-full" loading={submitting}>
            {submitting ? 'Entrando…' : 'Entrar'}
          </Button>
        </form>
      </div>
    </main>
  )
}
