import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import AdminShell from '../AdminShell'
import { Button, Notice } from '../ui'

export default function AdminMfis() {
  const [data, setData] = useState(null)
  const [page, setPage] = useState(1)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)

  const load = useCallback(async () => {
    try {
      setData(await api(`/admin/mfis/pending?page=${page}&size=20`))
    } catch (e) { setError(messageOf(e)) }
  }, [page])

  useEffect(() => { load() }, [load])

  async function act(mfiId, action, label) {
    const note = prompt(`Note pour ${label} (optionnelle) :`)
    if (note === null) return
    setError(null)
    setInfo(null)
    try {
      const res = await api(`/admin/mfis/${mfiId}/${action}`, {
        method: 'POST', body: { note: note || null },
      })
      setInfo(res.message)
      await load()
    } catch (e) { setError(messageOf(e)) }
  }

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : ''

  return (
    <AdminShell>
      <h1 className="text-2xl font-semibold text-ink-900">Institutions financières</h1>

      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      {!data && !error && <p className="text-ink-500">Chargement…</p>}

      {data?.data.length === 0 && (
        <p className="text-ink-600">Aucune institution en attente.</p>
      )}

      <div className="space-y-4">
        {data?.data.map((m) => (
          <article key={m.id} className="rounded-md border border-slate-200 bg-white p-6 space-y-2">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h3 className="font-semibold text-ink-900">{m.institutionName}</h3>
              <span className="text-xs text-ink-500">{ts(m.createdAt)}</span>
            </div>
            <p className="text-sm text-ink-600">
              Licence : {m.licenseNumber} · Contact : {m.contactName}
            </p>
            <p className="text-sm text-ink-600">
              {m.email} · {m.phoneNumber}
            </p>
            <div className="flex gap-3">
              <Button onClick={() => act(m.id, 'approve', "l'approbation")}>Approuver</Button>
              <Button variant="secondary" onClick={() => act(m.id, 'reject', 'le refus')}>Refuser</Button>
              <button
                onClick={() => act(m.id, 'suspend', 'la suspension')}
                className="text-sm text-red-600 hover:underline"
              >
                Suspendre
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
