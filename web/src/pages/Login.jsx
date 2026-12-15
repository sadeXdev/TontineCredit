import { useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { messageOf } from '../lib/errors'
import { Button, Notice, Page, Field, PhoneField } from '../ui'

export default function Login() {
  const { user, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [phone, setPhone] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  if (user) return <Navigate to="/" replace />

  async function submit(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await login(phone, password)
      navigate('/', { replace: true })
    } catch (err) {
      setError(
        err.message === 'WRONG_PORTAL'
          ? 'Ce portail est réservé aux membres.'
          : messageOf(err),
      )
    } finally {
      setBusy(false)
    }
  }

  return (
    <Page title="Connexion">
      {location.state?.registered && <Notice kind="ok">Compte créé. Vous pouvez vous connecter.</Notice>}
      <form onSubmit={submit} className="space-y-4">
        <PhoneField value={phone} onChange={setPhone} />
        <Field
          label="Mot de passe"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        {error && <Notice>{error}</Notice>}
        <Button type="submit" disabled={busy || phone.length !== 8 || !password}>
          {busy ? 'Connexion…' : 'Se connecter'}
        </Button>
      </form>
      <p className="text-sm text-ink-600">
        Pas encore de compte ?{' '}
        <Link to="/register" className="font-medium text-brand-600 hover:underline">
          Créer un compte
        </Link>
      </p>
    </Page>
  )
}