import { loadSession } from './session.js'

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
  let parseFailed = false
  const data =
    res.status === 204
      ? null
      : await res.json().catch((err) => {
          // Aborted while the body was being read: the caller cancelled this request, do not report a result for it.
          if (err?.name === 'AbortError') throw err
          parseFailed = true
          return null
        })
  if (res.status === 401 && !skipAuthRedirect) onUnauthorized()
  if (!res.ok) throw new ApiError(res.status, data)
  // 2xx whose body is not JSON (HTML from a misrouted proxy, truncated body): a broken contract, never a success.
  if (parseFailed) throw new ApiError(res.status, null)
  return data
}

// List endpoints always answer a JSON array: anything else is a failure, never a legitimate "empty" state.
export async function apiList(path, options) {
  const data = await api(path, options)
  if (!Array.isArray(data)) throw new ApiError(0, null)
  return data
}

export const login = (email, senha) =>
  api('/auth/login', { method: 'POST', body: { email, senha }, skipAuthRedirect: true })

// No trailing slash: the gateway denies trailing-slash paths.
export const minhasNotificacoes = (signal) => apiList('/notificacoes/minhas', { signal })

export const listarUnidades = (signal) => apiList('/unidades', { signal })
export const listarTiposInfracao = (signal) => apiList('/tipos-infracao', { signal })

// Only non-empty filters are sent; the server binds them to a typed enum / Long.
export function listarNotificacoes({ unidadeId, status } = {}, signal) {
  const params = new URLSearchParams()
  if (unidadeId) params.set('unidadeId', unidadeId)
  if (status) params.set('status', status)
  const qs = params.toString()
  return apiList('/notificacoes' + (qs ? '?' + qs : ''), { signal })
}

export const criarNotificacao = (body) => api('/notificacoes', { method: 'POST', body })

// Ids go into URL paths: 1-18 digits only. A longer number overflows Long server-side and answers 400 instead of 404.
export const idValido = (id) => /^\d{1,18}$/.test(String(id ?? ''))

const isPlainObject = (v) => v !== null && typeof v === 'object' && !Array.isArray(v)

// Single-object endpoints always answer a JSON object: anything else is a broken contract.
async function apiObject(path, options) {
  const data = await api(path, options)
  if (!isPlainObject(data)) throw new ApiError(0, null)
  return data
}

export const obterNotificacao = (id, signal) => apiObject(`/notificacoes/${id}`, { signal })

// 404 is the expected "no dispute" answer (or a dispute of another owner): null, not a failure.
export async function obterContestacaoPorNotificacao(id, signal) {
  try {
    return await apiObject(`/contestacoes/notificacao/${id}`, { signal })
  } catch (err) {
    if (err instanceof ApiError && err.status === 404) return null
    throw err
  }
}

export const criarContestacao = ({ notificacaoId, texto }) =>
  api('/contestacoes', { method: 'POST', body: { notificacaoId, texto } })

export const aceitarContestacao = (id, { justificativa } = {}) =>
  api(`/contestacoes/${id}/aceitar`, { method: 'POST', body: { justificativa: justificativa ?? null } })

export const rejeitarContestacao = (id, { justificativa }) =>
  api(`/contestacoes/${id}/rejeitar`, { method: 'POST', body: { justificativa } })
