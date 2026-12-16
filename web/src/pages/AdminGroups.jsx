import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { FREQUENCY, fcfa } from '../lib/format'
import AdminShell from '../AdminShell'
import { Button, Notice } from '../ui'

export default function AdminGroups() {
  const [data, setData] = useState(null)
  const [page, setPage] = useState(1)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)

  const load = useCallback(async () => {
    try {
      setData(await api(`/admin/groups/pending?page=${page}&size=20`))
    } catch (e) { setError(messageOf(e)) }
  }, [page])

  useEffect(() => { load() }, [load])

  async function approve(groupId, note) {
    setError(null)
    setInfo(null)
    try {
      await api(`/admin/groups/${groupId}/approve`, {
        method: 'POST', body: { note: note || null },
      })
      setInfo('Groupe approuvé.')
      await load()
    } catch (e) { setError(messageOf(e)) }
  }

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : ''

  return (
    <AdminShell>
      <h1 className="text-2xl font-semibold text-ink-900">Groupes en attente</h1>
      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      {!data && !error && <p className="text-ink-500">Chargement…</p>}

      {data?.data.length === 0 && (
        <p className="text-ink-600">Aucun groupe en attente d'approbation.</p>
      )}

      <div className="space-y-6">
        {data?.data.map((g) => (
          <GroupCard key={g.id} group={g} ts={ts} onApprove={approve} />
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

function GroupCard({ group: g, ts, onApprove }) {
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)

  async function handle() {
    setBusy(true)
    await onApprove(g.id, note)
    setBusy(false)
  }

  return (
    <article className="rounded-md border border-slate-200 bg-white p-6 space-y-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h3 className="text-lg font-semibold text-ink-900">{g.name}</h3>
        <span className="text-xs text-ink-500">{ts(g.createdAt)}</span>
      </div>
      <p className="text-sm text-ink-600">
        Manager : {g.managerName} · {fcfa(g.contributionAmount)} · {FREQUENCY[g.frequency] ?? g.frequency}
      </p>
      <p className="text-sm text-ink-600">
        {g.acceptedMembers} / {g.maxMembers} membres · Rôles assignés : {g.rolesAssigned ? 'Oui' : 'Non'}
      </p>
      <div className="flex items-end gap-3">
        <label className="block flex-1">
          <span className="text-sm font-medium text-ink-800">Note (optionnelle)</span>
          <input
            type="text"
            value={note}
            onChange={(e) => setNote(e.target.value)}
            maxLength={500}
            className="mt-1 h-10 w-full rounded-md border border-slate-300 bg-white px-3 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
          />
        </label>
        <Button onClick={handle} disabled={busy}>
          {busy ? 'Approbation…' : 'Approuver'}
        </Button>
      </div>
    </article>
  )
}
