import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import AdminShell from '../AdminShell'
import { Button, Field, Notice } from '../ui'

export default function AdminAdmins() {
  const [data, setData] = useState(null)
  const [page, setPage] = useState(1)
  const [showCreate, setShowCreate] = useState(false)
  const [created, setCreated] = useState(null)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)

  const load = useCallback(async () => {
    try {
      setData(await api(`/admin/admins?page=${page}&size=20`))
    } catch (e) { setError(messageOf(e)) }
  }, [page])

  useEffect(() => { load() }, [load])

  async function create(form) {
    setError(null)
    setInfo(null)
    setCreated(null)
    try {
      const res = await api('/admin/admins', { method: 'POST', body: form })
      setCreated(res)
      setShowCreate(false)
      setInfo('Administrateur créé.')
      await load()
    } catch (e) { setError(messageOf(e)) }
  }

  async function toggle(adminId, active) {
    setError(null)
    setInfo(null)
    try {
      await api(`/admin/admins/${adminId}/${active ? 'reactivate' : 'deactivate'}`, { method: 'POST' })
      setInfo(active ? 'Compte réactivé.' : 'Compte désactivé.')
      await load()
    } catch (e) { setError(messageOf(e)) }
  }

  async function reset2fa(adminId) {
    if (!confirm('Réinitialiser la 2FA de cet administrateur ?')) return
    setError(null)
    setInfo(null)
    try {
      const res = await api(`/admin/admins/${adminId}/reset-2fa`, { method: 'POST' })
      setInfo(res.message)
    } catch (e) { setError(messageOf(e)) }
  }

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : '—'

  return (
    <AdminShell>
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-semibold text-ink-900">Administrateurs</h1>
        {!showCreate && (
          <Button onClick={() => setShowCreate(true)}>Créer un administrateur</Button>
        )}
      </div>

      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      {created && (
        <section className="rounded-md border border-brand-200 bg-brand-50 p-6 space-y-2">
          <p className="text-sm font-medium text-ink-800">
            Mot de passe temporaire pour {created.admin.fullName} :
          </p>
          <p className="break-all font-mono text-lg text-ink-900">{created.temporaryPassword}</p>
          <p className="text-xs text-ink-500">Ce mot de passe ne sera plus affiché.</p>
        </section>
      )}

      {showCreate && <CreateForm onCreate={create} onCancel={() => setShowCreate(false)} />}

      {!data && !error && <p className="text-ink-500">Chargement…</p>}

      {data?.data.length === 0 && <p className="text-ink-600">Aucun administrateur.</p>}

      <div className="space-y-4">
        {data?.data.map((a) => (
          <article key={a.id} className="rounded-md border border-slate-200 bg-white p-6">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h3 className="font-semibold text-ink-900">{a.fullName}</h3>
              <span className={`text-sm ${a.active ? 'text-green-700' : 'text-red-600'}`}>
                {a.active ? 'Actif' : 'Désactivé'}
              </span>
            </div>
            <p className="mt-1 text-sm text-ink-600">
              {a.email} · {a.role === 'SUPER_ADMIN' ? 'Super admin' : 'Admin'}
              {a.scope ? ` · ${a.scope}` : ''}
            </p>
            <p className="mt-1 text-xs text-ink-500">
              Créé {ts(a.createdAt)} · Dernière connexion {ts(a.lastLoginAt)}
            </p>
            <div className="mt-3 flex gap-3">
              <Button
                variant="secondary"
                onClick={() => toggle(a.id, !a.active)}
              >
                {a.active ? 'Désactiver' : 'Réactiver'}
              </Button>
              <button
                onClick={() => reset2fa(a.id)}
                className="text-sm text-brand-600 hover:underline"
              >
                Réinitialiser 2FA
              </button>
            </div>
          </article>
        ))}
      </div>

      {data && data.totalPages > 1 && (
        <div className="flex gap-3">
          <Button variant="secondary" disabled={page <= 1} onClick={() => setPage(page - 1)}>Précédent</Button>
          <span className="flex items-center text-sm text-ink-600">{page} / {data.totalPages}</span>
          <Button variant="secondary" disabled={page >= data.totalPages} onClick={() => setPage(page + 1)}>Suivant</Button>
        </div>
      )}
    </AdminShell>
  )
}

function CreateForm({ onCreate, onCancel }) {
  const [form, setForm] = useState({ fullName: '', email: '', phoneNumber: '', scope: '' })
  const [busy, setBusy] = useState(false)

  function set(key) {
    return (e) => setForm((f) => ({ ...f, [key]: e.target.value }))
  }

  async function submit(e) {
    e.preventDefault()
    setBusy(true)
    await onCreate({
      fullName: form.fullName,
      email: form.email,
      phoneNumber: form.phoneNumber || null,
      scope: form.scope || null,
    })
    setBusy(false)
  }

  return (
    <form onSubmit={submit} className="max-w-md space-y-4 rounded-md border border-slate-200 bg-white p-6">
      <Field label="Nom complet" value={form.fullName} onChange={set('fullName')} />
      <Field label="E-mail" type="email" value={form.email} onChange={set('email')} />
      <Field label="Téléphone (optionnel)" value={form.phoneNumber} onChange={set('phoneNumber')} />
      <Field label="Périmètre (optionnel)" value={form.scope} onChange={set('scope')} />
      <div className="flex gap-3">
        <Button type="submit" disabled={busy || !form.fullName || !form.email}>
          {busy ? 'Création…' : 'Créer'}
        </Button>
        <Button variant="secondary" onClick={onCancel}>Annuler</Button>
      </div>
    </form>
  )
}
