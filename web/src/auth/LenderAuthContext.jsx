import { createContext, useContext, useEffect, useState } from 'react'
import { api, refreshSession, setAccessToken } from '../lib/api'

const LenderAuthContext = createContext(null)

export function LenderAuthProvider({ children }) {
  const [lender, setLender] = useState(null)
  const [ready, setReady] = useState(false)

  useEffect(() => {
    let alive = true
    ;(async () => {
      if (await refreshSession()) {
        try {
          const me = await api('/mfi/me')
          if (alive) setLender(me)
        } catch {
          // not a lender session
        }
      }
      if (alive) setReady(true)
    })()
    return () => { alive = false }
  }, [])

  async function login(email, password) {
    const res = await api('/auth/mfi/login', {
      method: 'POST',
      auth: false,
      body: { email, password },
    })
    setAccessToken(res.accessToken)
    setLender(await api('/mfi/me'))
  }

  async function logout() {
    try { await api('/auth/logout', { method: 'POST', auth: false }) } catch {}
    setAccessToken(null)
    setLender(null)
  }

  return (
    <LenderAuthContext.Provider value={{ lender, ready, login, logout }}>
      {children}
    </LenderAuthContext.Provider>
  )
}

export function useLenderAuth() {
  return useContext(LenderAuthContext)
}
