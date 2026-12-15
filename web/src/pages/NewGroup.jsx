import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { FREQUENCY } from '../lib/format'
import Shell from '../Shell'
import { Button, Field, Notice } from '../ui'

export default function NewGroup() {
  const navigate = useNavigate()
  const [form, setForm] = useState({
    name: '', contributionAmount: '', frequency: 'weekly', maxMembers: '5', whatsappLink: '',
  })
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value })

  async function submit(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const group = await api('/groups', {
        method: 'POST',
        body: {
          name: form.name.trim(),
          contributionAmount: Number(form.contributionAmount),
          frequency: form.frequency,
          maxMembers: Number(form.maxMembers),
          whatsappLink: form.whatsappLink.trim() || null,
        },
      })
      navigate(`/groups/${group.id}`, { replace: true })
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Shell>
      <Link to="/" className="text-sm text-brand-600 hover:underline">← Retour</Link>
      <h1 className="text-2xl font-semibold text-ink-900">Créer un groupe</h1>
      <form onSubmit={submit} className="max-w-md space-y-4">
        <Field label="Nom du groupe" value={form.name} onChange={set('name')} />
        <Field
          label="Cotisation par membre (FCFA)"
          type="number"
          min="1"
          hint="Fixe pour toute la durée du groupe."
          value={form.contributionAmount}
          onChange={set('contributionAmount')}
        />
        <label className="block">
          <span className="text-sm font-medium text-ink-800">Fréquence</span>
          <select
            value={form.frequency}
            onChange={set('frequency')}
            className="mt-1 h-10 w-full rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
          >
            {Object.entries(FREQUENCY).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
        </label>
        <Field
          label="Nombre maximum de membres"
          type="number"
          min="3"
          max="50"
          value={form.maxMembers}
          onChange={set('maxMembers')}
        />
        <Field
          label="Lien du groupe WhatsApp (facultatif)"
          placeholder="https://chat.whatsapp.com/..."
          value={form.whatsappLink}
          onChange={set('whatsappLink')}
        />
        {error && <Notice>{error}</Notice>}
        <Button type="submit" disabled={busy || !form.name.trim() || !form.contributionAmount}>
          {busy ? 'Création…' : 'Créer le groupe'}
        </Button>
      </form>
    </Shell>
  )
}