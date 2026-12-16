import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { Button, Field, Notice, Page, PhoneField } from '../ui'

export default function LenderRegister() {
  const navigate = useNavigate()
  const [form, setForm] = useState({
    institutionName: '', licenseNumber: '', contactName: '',
    email: '', phoneNumber: '', password: '',
  })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  function set(key) {
    return (e) => setForm((f) => ({ ...f, [key]: typeof e === 'string' ? e : e.target.value }))
  }

  async function submit(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await api('/auth/mfi/register', {
        method: 'POST', auth: false,
        body: { ...form, phoneNumber: `+235${form.phoneNumber}` },
      })
      navigate('/lender/login', { replace: true, state: { registered: true } })
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  const valid = form.institutionName && form.licenseNumber && form.contactName
    && form.email && form.phoneNumber.length === 8 && form.password.length >= 10

  return (
    <Page title="Inscription institution">
      <form onSubmit={submit} className="space-y-4">
        <Field label="Nom de l'institution" value={form.institutionName} onChange={set('institutionName')} />
        <Field label="Numéro de licence" value={form.licenseNumber} onChange={set('licenseNumber')} />
        <Field label="Nom du contact" value={form.contactName} onChange={set('contactName')} />
        <Field label="E-mail" type="email" autoComplete="email" value={form.email} onChange={set('email')} />
        <PhoneField label="Téléphone" value={form.phoneNumber} onChange={set('phoneNumber')} />
        <Field
          label="Mot de passe"
          type="password"
          autoComplete="new-password"
          hint="10 caractères minimum."
          value={form.password}
          onChange={set('password')}
        />
        {error && <Notice>{error}</Notice>}
        <Button type="submit" disabled={busy || !valid}>
          {busy ? 'Envoi…' : 'Soumettre la demande'}
        </Button>
      </form>
      <p className="text-sm text-ink-600">
        Votre demande sera examinée par l'administration.{' '}
        <Link to="/lender/login" className="font-medium text-brand-600 hover:underline">
          Déjà inscrit ?
        </Link>
      </p>
    </Page>
  )
}
