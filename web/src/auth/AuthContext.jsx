import { createContext, useContext, useEffect, useState } from 'react'
import { api, refreshSession, setAccessToken } from '../lib/api'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [ready, setReady] = useState(false)

  // After a page reload the access token is gone: the HttpOnly cookie brings a new one.
  useEffect(() => {
    let alive = true
    ;(async () => {
      if (await refreshSession()) {
        try {
          const me = await api('/members/me')
          if (alive) setUser(me)
        } catch {
          // not a member session (admin or lender): stay signed out here
        }
      }
      if (alive) setReady(true)
    })()
    return () => {
      alive = false
    }
  }, [])

  async function login(phoneDigits, password) {
    const res = await api('/auth/login', {
      method: 'POST',
      auth: false,
      body: { phoneNumber: `+235${phoneDigits}`, password },
    })
    if (res.role !== 'MEMBER') {
      setAccessToken(null)
      throw new Error('WRONG_PORTAL')
    }
    setAccessToken(res.accessToken)
    setUser(await api('/members/me'))
  }

  async function logout() {
    try {
      await api('/auth/logout', { method: 'POST', auth: false })
    } catch {
      // the local session ends either way
    }
    setAccessToken(null)
    setUser(null)
  }

  return <AuthContext.Provider value={{ user, ready, login, logout }}>{children}</AuthContext.Provider>
}

export function useAuth() {
  return useContext(AuthContext)
}