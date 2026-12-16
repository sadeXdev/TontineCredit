import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useLenderAuth } from '../auth/LenderAuthContext'
import { messageOf } from '../lib/errors'
import { Button, Field, Notice, Page } from '../ui'

export default function LenderLogin() {
  const navigate = useNavigate()
  const { login } = useLenderAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function submit(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await login(email, password)
      navigate('/lender', { replace: true })
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Page title="Espace prêteur">
      <form onSubmit={submit} className="space-y-4">
        <Field label="E-mail" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        <Field label="Mot de passe" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
        {error && <Notice>{error}</Notice>}
        <Button type="submit" disabled={busy || !email || !password}>
          {busy ? 'Connexion…' : 'Se connecter'}
        </Button>
      </form>
      <p className="text-sm text-ink-600">
        Pas encore inscrit ?{' '}
        <Link to="/lender/register" className="font-medium text-brand-600 hover:underline">
          Demander un accès
        </Link>
      </p>
      <p className="text-sm text-ink-600">
        <Link to="/login" className="font-medium text-brand-600 hover:underline">
          Retour au portail membre
        </Link>
      </p>
    </Page>
  )
}
