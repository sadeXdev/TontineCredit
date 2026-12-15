import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { Button, Field, Notice, Page, PhoneField } from '../ui'

// A stable id for this browser. It is not a secret: it only lets the platform notice shared devices.
function deviceId() {
  try {
    let id = localStorage.getItem('device_id')
    if (!id) {
      id = crypto.randomUUID()
      localStorage.setItem('device_id', id)
    }
    return id
  } catch {
    return null
  }
}

const PASSWORD_RULE = /^(?=.*[0-9])(?=.*[^A-Za-z0-9]).{8,72}$/

export default function Register() {
  const navigate = useNavigate()
  const [step, setStep] = useState(1)
  const [phone, setPhone] = useState('')
  const [form, setForm] = useState({
    fullName: '', nationalId: '', otp: '', dateOfBirth: '', region: '', password: '', confirm: '',
  })
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function sendCode(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await api('/auth/register/request-otp', {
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

  async function register(e) {
    e.preventDefault()
    setError(null)
    if (!PASSWORD_RULE.test(form.password)) {
      setError('Mot de passe : 8 à 72 caractères, au moins un chiffre et un caractère spécial.')
      return
    }
    if (form.password !== form.confirm) {
      setError('Les deux mots de passe ne sont pas identiques.')
      return
    }
    setBusy(true)
    try {
      await api('/auth/register', {
        method: 'POST',
        auth: false,
        body: {
          fullName: form.fullName.trim(),
          nationalId: form.nationalId.trim(),
          phoneNumber: `+235${phone}`,
          otp: form.otp,
          password: form.password,
          dateOfBirth: form.dateOfBirth,
          region: form.region.trim() || null,
          deviceFingerprint: deviceId(),
        },
      })
      navigate('/login', { replace: true, state: { registered: true } })
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Page title="Créer un compte">
      {step === 1 ? (
        <form onSubmit={sendCode} className="space-y-4">
          <PhoneField value={phone} onChange={setPhone} />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || phone.length !== 8}>
            {busy ? 'Envoi…' : 'Recevoir le code'}
          </Button>
        </form>
      ) : (
        <form onSubmit={register} className="space-y-4">
          {info && <Notice kind="ok">{info}</Notice>}
          <Field label="Code reçu par SMS" inputMode="numeric" maxLength={6} value={form.otp} onChange={set('otp')} />
          <Field label="Nom complet" value={form.fullName} onChange={set('fullName')} />
          <Field label="Numéro de carte d’identité" value={form.nationalId} onChange={set('nationalId')} />
          <Field label="Date de naissance" type="date" value={form.dateOfBirth} onChange={set('dateOfBirth')} />
          <Field label="Région (facultatif)" value={form.region} onChange={set('region')} />
          <Field
            label="Mot de passe"
            type="password"
            autoComplete="new-password"
            hint="8 caractères minimum, avec un chiffre et un caractère spécial."
            value={form.password}
            onChange={set('password')}
          />
          <Field
            label="Confirmer le mot de passe"
            type="password"
            autoComplete="new-password"
            value={form.confirm}
            onChange={set('confirm')}
          />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy}>
            {busy ? 'Création…' : 'Créer mon compte'}
          </Button>
        </form>
      )}
      <p className="text-sm text-ink-600">
        Déjà inscrit ?{' '}
        <Link to="/login" className="font-medium text-brand-600 hover:underline">
          Se connecter
        </Link>
      </p>
    </Page>
  )
}