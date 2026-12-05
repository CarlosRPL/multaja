import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router'
import { api, setUnauthorizedHandler } from '../lib/api.js'
import { clearSession, loadSession, saveSession } from '../lib/session.js'

const AuthContext = createContext(null)

// Must render inside <BrowserRouter> (uses useNavigate).
export function AuthProvider({ children }) {
  const navigate = useNavigate()
  // Lazy init: the stored session is available on first render (no flash of /login).
  const [session, setSession] = useState(loadSession)

  const signIn = useCallback((s) => {
    saveSession(s)
    setSession(s)
  }, [])

  const signOut = useCallback(() => {
    clearSession()
    setSession(null)
    navigate('/login', { replace: true })
  }, [navigate])

  // Any non-login 401 (tampered or expired token) ends the session.
  useEffect(() => {
    setUnauthorizedHandler(() => {
      clearSession()
      setSession(null)
      navigate('/login', { replace: true, state: { expired: true } })
    })
    return () => setUnauthorizedHandler(() => {})
  }, [navigate])

  // Validate a stored session on start; rendering is never blocked by this.
  useEffect(() => {
    const stored = loadSession()
    if (!stored) return
    let cancelled = false
    api('/auth/me')
      .then((usuario) => {
        if (cancelled || !usuario) return
        const current = loadSession()
        if (!current) return
        const refreshed = { ...current, usuario }
        saveSession(refreshed)
        setSession(refreshed)
      })
      .catch(() => {
        /* 401 handled by the unauthorized handler; other errors keep the session */
      })
    return () => {
      cancelled = true
    }
  }, [])

  const value = useMemo(
    () => ({ session, usuario: session?.usuario ?? null, signIn, signOut }),
    [session, signIn, signOut],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
