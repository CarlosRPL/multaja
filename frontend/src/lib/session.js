const KEY = 'multaja.session'

// Corrupt or missing JSON is treated as logged out; this function never throws.
export function loadSession() {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return null
    const s = JSON.parse(raw)
    if (
      s &&
      typeof s.token === 'string' &&
      s.usuario &&
      (s.usuario.perfil === 'ADMIN' || s.usuario.perfil === 'PROPRIETARIO')
    ) {
      return s
    }
  } catch {
    /* corrupt => logged out */
  }
  try {
    localStorage.removeItem(KEY)
  } catch {
    /* storage unavailable */
  }
  return null
}

export const saveSession = (s) => localStorage.setItem(KEY, JSON.stringify(s))
export const clearSession = () => localStorage.removeItem(KEY)
export const homeFor = (perfil) => (perfil === 'ADMIN' ? '/admin' : '/proprietario')
