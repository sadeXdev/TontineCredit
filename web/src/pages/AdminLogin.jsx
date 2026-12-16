import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAdminAuth } from '../auth/AdminAuthContext'
import { api, setAccessToken } from '../lib/api'
import { messageOf } from '../lib/errors'
import { Button, Field, Notice, Page } from '../ui'

export default function AdminLogin() {
  const navigate = useNavigate()
  const { setLoggedIn, fetchProfile } = useAdminAuth()
  const [step, setStep] = useState('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [challengeId, setChallengeId] = useState(null)
  const [newPwd, setNewPwd] = useState('')
  const [totpCode, setTotpCode] = useState('')
  const [setupData, setSetupData] = useState(null)
  const [recoveryCodes, setRecoveryCodes] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function handleTokens(accessToken) {
    setLoggedIn(accessToken)
    await fetchProfile()
    navigate('/admin', { replace: true })
  }

  async function login(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await api('/auth/admin/login', {
        method: 'POST', auth: false, body: { email, password },
      })
      if (res.accessToken) {
        await handleTokens(res.accessToken)
        return
      }
      setChallengeId(res.challengeId)
      if (res.status === 'password_change_required') setStep('password')
      else if (res.status === '2fa_setup_required') {
        const setup = await api('/auth/admin/2fa/setup', {
          method: 'POST', auth: false, body: { challengeId: res.challengeId },
        })
        setSetupData(setup)
        setStep('2fa-setup')
      } else {
        setStep('2fa')
      }
    } catch (err) { setError(messageOf(err)) } finally { setBusy(false) }
  }

  async function changePassword(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await api('/auth/admin/password/change', {
        method: 'POST', auth: false, body: { challengeId, newPassword: newPwd },
      })
      if (res.accessToken) {
        await handleTokens(res.accessToken)
        return
      }
      setChallengeId(res.challengeId)
      if (res.status === '2fa_setup_required') {
        const setup = await api('/auth/admin/2fa/setup', {
          method: 'POST', auth: false, body: { challengeId: res.challengeId },
        })
        setSetupData(setup)
        setStep('2fa-setup')
      } else {
        setStep('2fa')
      }
    } catch (err) { setError(messageOf(err)) } finally { setBusy(false) }
  }

  async function setupConfirm(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await api('/auth/admin/2fa/setup/confirm', {
        method: 'POST', auth: false, body: { challengeId, code: totpCode },
      })
      setRecoveryCodes(res.recoveryCodes)
      setAccessToken(res.login.accessToken)
      setStep('recovery-codes')
    } catch (err) { setError(messageOf(err)) } finally { setBusy(false) }
  }

  async function verify2fa(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await api('/auth/admin/2fa/verify', {
        method: 'POST', auth: false, body: { challengeId, code: totpCode },
      })
      await handleTokens(res.accessToken)
    } catch (err) { setError(messageOf(err)) } finally { setBusy(false) }
  }

  async function finishSetup() {
    await fetchProfile()
    navigate('/admin', { replace: true })
  }

  return (
    <Page title="Administration">
      {step === 'login' && (
        <form onSubmit={login} className="space-y-4">
          <Field label="E-mail" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />
          <Field label="Mot de passe" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || !email || !password}>
            {busy ? 'Connexion…' : 'Se connecter'}
          </Button>
        </form>
      )}

      {step === 'password' && (
        <form onSubmit={changePassword} className="space-y-4">
          <p className="text-sm text-ink-600">Vous devez choisir un nouveau mot de passe.</p>
          <Field
            label="Nouveau mot de passe"
            type="password"
            autoComplete="new-password"
            value={newPwd}
            onChange={(e) => setNewPwd(e.target.value)}
          />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || !newPwd}>
            {busy ? 'Modification…' : 'Modifier le mot de passe'}
          </Button>
        </form>
      )}

      {step === '2fa-setup' && (
        <form onSubmit={setupConfirm} className="space-y-4">
          <p className="text-sm text-ink-600">
            Configurez la double authentification. Scannez ce code dans votre application d'authentification.
          </p>
          {setupData && (
            <div className="space-y-2 rounded-md border border-slate-200 bg-white p-4">
              <p className="text-xs text-ink-500">Clé secrète (saisie manuelle) :</p>
              <p className="break-all font-mono text-sm text-ink-800">{setupData.secret}</p>
            </div>
          )}
          <Field
            label="Code à 6 chiffres"
            inputMode="numeric"
            maxLength={6}
            value={totpCode}
            onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
          />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || totpCode.length !== 6}>
            {busy ? 'Vérification…' : 'Confirmer'}
          </Button>
        </form>
      )}

      {step === '2fa' && (
        <form onSubmit={verify2fa} className="space-y-4">
          <p className="text-sm text-ink-600">Entrez le code de votre application d'authentification.</p>
          <Field
            label="Code à 6 chiffres"
            inputMode="numeric"
            maxLength={6}
            value={totpCode}
            onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
          />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || totpCode.length !== 6}>
            {busy ? 'Vérification…' : 'Vérifier'}
          </Button>
        </form>
      )}

      {step === 'recovery-codes' && (
        <div className="space-y-4">
          <p className="text-sm font-medium text-ink-800">
            Codes de récupération — conservez-les en lieu sûr. Ils ne seront plus affichés.
          </p>
          <div className="rounded-md border border-slate-200 bg-white p-4">
            <ul className="space-y-1 font-mono text-sm text-ink-800">
              {recoveryCodes?.map((c, i) => <li key={i}>{c}</li>)}
            </ul>
          </div>
          <Button onClick={finishSetup}>Continuer</Button>
        </div>
      )}
      <p className="text-sm text-ink-600">
        <Link to="/login" className="font-medium text-brand-600 hover:underline">
          Retour au portail membre
        </Link>
      </p>
    </Page>
  )
}
