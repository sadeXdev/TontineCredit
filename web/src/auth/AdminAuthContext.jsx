import { createContext, useContext, useEffect, useState } from 'react'
import { api, refreshSession, setAccessToken } from '../lib/api'

const AdminAuthContext = createContext(null)

export function AdminAuthProvider({ children }) {
  const [admin, setAdmin] = useState(null)
  const [ready, setReady] = useState(false)

  useEffect(() => {
    let alive = true
    ;(async () => {
      if (await refreshSession()) {
        try {
          const me = await api('/admin/me')
          if (alive) setAdmin(me)
        } catch {
          // not an admin session
        }
      }
      if (alive) setReady(true)
    })()
    return () => { alive = false }
  }, [])

  function setLoggedIn(accessToken) {
    setAccessToken(accessToken)
  }

  async function fetchProfile() {
    setAdmin(await api('/admin/me'))
  }

  async function logout() {
    try { await api('/auth/logout', { method: 'POST', auth: false }) } catch {}
    setAccessToken(null)
    setAdmin(null)
  }

  return (
    <AdminAuthContext.Provider value={{ admin, ready, setLoggedIn, fetchProfile, logout }}>
      {children}
    </AdminAuthContext.Provider>
  )
}

export function useAdminAuth() {
  return useContext(AdminAuthContext)
}
