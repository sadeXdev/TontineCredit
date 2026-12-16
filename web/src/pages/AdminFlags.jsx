import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import AdminShell from '../AdminShell'
import { Button, Notice } from '../ui'

const KIND_LABEL = {
  late_payment: 'Retard de paiement',
  missed_payment: 'Paiement manqué',
  suspicious_pattern: 'Schéma suspect',
}

export default function AdminFlags() {
  const [status, setStatus] = useState('open')
  const [kind, setKind] = useState('')
  const [data, setData] = useState(null)
  const [page, setPage] = useState(1)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      let url = `/admin/flags?status=${status}&page=${page}&size=20`
      if (kind) url += `&kind=${kind}`
      setData(await api(url))
    } catch (e) { setError(messageOf(e)) }
  }, [status, kind, page])

  useEffect(() => { load() }, [load])

  async function review(flagId, confirm) {
    const note = prompt(confirm ? 'Note de confirmation (optionnelle) :' : 'Note de rejet (optionnelle) :')
    if (note === null) return
    setError(null)
    setInfo(null)
    try {
      await api(`/admin/flags/${flagId}/${confirm ? 'confirm' : 'dismiss'}`, {
        method: 'POST', body: { note: note || null },
      })
      setInfo(confirm ? 'Anomalie confirmée.' : 'Anomalie classée sans suite.')
      await load()
    } catch (e) { setError(messageOf(e)) }
  }

  async function scan() {
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      const res = await api('/admin/flags/scan', { method: 'POST' })
      setInfo(`Scan terminé — ${res.created ?? 0} nouvelle(s) anomalie(s) détectée(s).`)
      await load()
    } catch (e) { setError(messageOf(e)) } finally { setBusy(false) }
  }

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : ''

  return (
    <AdminShell>
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-semibold text-ink-900">Anomalies</h1>
        <div className="flex gap-2">
          <Button variant="secondary" onClick={scan} disabled={busy}>
            {busy ? 'Scan…' : 'Lancer un scan'}
          </Button>
          {['open', 'confirmed', 'dismissed'].map((s) => (
            <button
              key={s}
              onClick={() => { setStatus(s); setPage(1) }}
              className={`rounded-md px-3 py-1.5 text-sm font-medium ${
                status === s ? 'bg-brand-600 text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100'
              }`}
            >
              {s === 'open' ? 'Ouvertes' : s === 'confirmed' ? 'Confirmées' : 'Classées'}
            </button>
          ))}
        </div>
      </div>

      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      {!data && !error && <p className="text-ink-500">Chargement…</p>}

      {data?.data.length === 0 && (
        <p className="text-ink-600">Aucune anomalie.</p>
      )}

      <div className="space-y-4">
        {data?.data.map((f) => (
          <article key={f.id} className="rounded-md border border-slate-200 bg-white p-6">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h3 className="font-semibold text-ink-900">{KIND_LABEL[f.kind] ?? f.kind}</h3>
              <span className="text-xs text-ink-500">{ts(f.createdAt)}</span>
            </div>
            <p className="mt-1 text-sm text-ink-600">
              {f.subjectType} · {f.subjectLabel}
            </p>
            <p className="mt-1 text-sm text-ink-800">{f.reason}</p>
            {f.reviewNote && (
              <p className="mt-2 text-sm italic text-ink-500">Note : « {f.reviewNote} »</p>
            )}
            {f.status === 'open' && (
              <div className="mt-3 flex gap-3">
                <Button onClick={() => review(f.id, true)}>Confirmer</Button>
                <Button variant="secondary" onClick={() => review(f.id, false)}>Classer</Button>
              </div>
            )}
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
