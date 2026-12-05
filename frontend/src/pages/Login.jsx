import { useState } from 'react'
import { useNavigate } from 'react-router'
import Button from '../components/Button.jsx'
import TextField from '../components/TextField.jsx'
import { login } from '../lib/api.js'
import { homeFor, saveSession } from '../lib/session.js'

export default function Login() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [senha, setSenha] = useState('')

  async function handleSubmit(e) {
    e.preventDefault()
    const { token, usuario } = await login(email.trim(), senha)
    saveSession({ token, usuario })
    navigate(homeFor(usuario.perfil), { replace: true })
  }

  return (
    <main className="flex min-h-screen justify-center pt-16 sm:items-center sm:pt-0">
      <div className="h-fit w-[calc(100%-32px)] max-w-[400px] rounded-lg border border-line bg-panel p-6 shadow-sm">
        <h1 className="text-[28px] leading-[1.2] font-semibold">MultaJá</h1>
        <p className="text-ink-muted">Acesse sua conta para continuar</p>
        <form onSubmit={handleSubmit} noValidate className="mt-6">
          <TextField
            id="email"
            label="E-mail"
            type="email"
            autoComplete="username"
            inputMode="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
          <TextField
            id="senha"
            label="Senha"
            type="password"
            autoComplete="current-password"
            className="mt-4"
            value={senha}
            onChange={(e) => setSenha(e.target.value)}
          />
          <Button type="submit" className="mt-6 w-full">
            Entrar
          </Button>
        </form>
      </div>
    </main>
  )
}
