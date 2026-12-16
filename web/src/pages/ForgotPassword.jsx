import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { Button, Field, Notice, Page, PhoneField } from '../ui'

const PASSWORD_RULE = /^(?=.*[0-9])(?=.*[^A-Za-z0-9]).{8,72}$/

export default function ForgotPassword() {
  const navigate = useNavigate()
  const [step, setStep] = useState(1)
  const [phone, setPhone] = useState('')
  const [otp, setOtp] = useState('')
  const [resetToken, setResetToken] = useState(null)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  async function requestOtp(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await api('/auth/recover/request-otp', {
        method: 'POST', auth: false, body: { phoneNumber: `+235${phone}` },
      })
      setInfo('Un code à 6 chiffres vous a été envoyé par SMS.')
      setStep(2)
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  async function verifyOtp(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await api('/auth/recover/verify-otp', {
        method: 'POST', auth: false, body: { phoneNumber: `+235${phone}`, otp },
      })
      setResetToken(res.resetToken)
      setInfo(null)
      setStep(3)
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  async function resetPassword(e) {
    e.preventDefault()
    setError(null)
    if (!PASSWORD_RULE.test(password)) {
      setError('Mot de passe : 8 à 72 caractères, au moins un chiffre et un caractère spécial.')
      return
    }
    if (password !== confirm) {
      setError('Les deux mots de passe ne sont pas identiques.')
      return
    }
    setBusy(true)
    try {
      await api('/auth/recover/reset-password', {
        method: 'POST', auth: false,
        body: { resetToken, newPassword: password, confirmPassword: confirm },
      })
      navigate('/login', { replace: true, state: { recovered: true } })
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Page title="Mot de passe oublié">
      {step === 1 && (
        <form onSubmit={requestOtp} className="space-y-4">
          <PhoneField value={phone} onChange={setPhone} />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || phone.length !== 8}>
            {busy ? 'Envoi…' : 'Recevoir le code'}
          </Button>
        </form>
      )}
      {step === 2 && (
        <form onSubmit={verifyOtp} className="space-y-4">
          {info && <Notice kind="ok">{info}</Notice>}
          <Field label="Code reçu par SMS" inputMode="numeric" maxLength={6} value={otp} onChange={(e) => setOtp(e.target.value)} />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || otp.length !== 6}>
            {busy ? 'Vérification…' : 'Vérifier le code'}
          </Button>
        </form>
      )}
      {step === 3 && (
        <form onSubmit={resetPassword} className="space-y-4">
          <Field
            label="Nouveau mot de passe"
            type="password"
            autoComplete="new-password"
            hint="8 caractères minimum, avec un chiffre et un caractère spécial."
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <Field
            label="Confirmer le mot de passe"
            type="password"
            autoComplete="new-password"
            value={confirm}
            onChange={(e) => setConfirm(e.target.value)}
          />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy}>
            {busy ? 'Modification…' : 'Réinitialiser le mot de passe'}
          </Button>
        </form>
      )}
      <p className="text-sm text-ink-600">
        <Link to="/login" className="font-medium text-brand-600 hover:underline">
          Retour à la connexion
        </Link>
      </p>
    </Page>
  )
}
