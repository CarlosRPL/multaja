import { loadSession } from './session'

let onUnauthorized = () => {}
export const setUnauthorizedHandler = (fn) => {
  onUnauthorized = fn
}

export class ApiError extends Error {
  constructor(status, body) {
    super(`HTTP ${status}`)
    this.status = status
    this.body = body
  }
}

// Same-origin relative base path: Vite dev proxy in development, nginx in Docker.
export async function api(path, { method = 'GET', body, skipAuthRedirect = false, signal } = {}) {
  const headers = { Accept: 'application/json' }
  const session = loadSession()
  if (session) headers.Authorization = `Bearer ${session.token}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  let res
  try {
    res = await fetch(`/api${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
      signal,
    })
  } catch (err) {
    if (err?.name === 'AbortError') throw err
    throw new ApiError(0, null)
  }
  const data = res.status === 204 ? null : await res.json().catch(() => null)
  if (res.status === 401 && !skipAuthRedirect) onUnauthorized()
  if (!res.ok) throw new ApiError(res.status, data)
  return data
}

export const login = (email, senha) =>
  api('/auth/login', { method: 'POST', body: { email, senha }, skipAuthRedirect: true })

// No trailing slash: the gateway denies trailing-slash paths.
export const minhasNotificacoes = (signal) => api('/notificacoes/minhas', { signal })
