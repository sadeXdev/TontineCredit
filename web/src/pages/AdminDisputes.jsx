import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { fcfa } from '../lib/format'
import AdminShell from '../AdminShell'
import { Button, Notice } from '../ui'

const RESOLUTION_TYPES = [
  { value: 'payout_confirmed', label: 'Versement confirmé' },
  { value: 'payout_cancelled', label: 'Versement annulé' },
  { value: 'partial_payout', label: 'Versement partiel' },
]

export default function AdminDisputes() {
  const [status, setStatus] = useState('open')
  const [data, setData] = useState(null)
  const [page, setPage] = useState(1)
  const [selected, setSelected] = useState(null)
  const [detail, setDetail] = useState(null)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)

  const load = useCallback(async () => {
    try {
      setData(await api(`/admin/disputes?status=${status}&page=${page}&size=20`))
    } catch (e) { setError(messageOf(e)) }
  }, [status, page])

  useEffect(() => { load() }, [load])

  async function viewDetail(id) {
    setError(null)
    setDetail(null)
    setSelected(id)
    try {
      setDetail(await api(`/admin/disputes/${id}`))
    } catch (e) { setError(messageOf(e)) }
  }

  async function resolve(disputeId, resolutionType, note) {
    setError(null)
    setInfo(null)
    try {
      await api(`/admin/disputes/${disputeId}/resolve`, {
        method: 'POST', body: { resolutionType, note: note || null },
      })
      setInfo('Litige résolu.')
      setSelected(null)
      setDetail(null)
      await load()
    } catch (e) { setError(messageOf(e)) }
  }

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : ''

  return (
    <AdminShell>
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-semibold text-ink-900">Litiges</h1>
        <div className="flex gap-2">
          {['open', 'resolved'].map((s) => (
            <button
              key={s}
              onClick={() => { setStatus(s); setPage(1); setSelected(null) }}
              className={`rounded-md px-3 py-1.5 text-sm font-medium ${
                status === s ? 'bg-brand-600 text-white' : 'bg-ink-50 text-ink-600 hover:bg-ink-100'
              }`}
            >
              {s === 'open' ? 'Ouverts' : 'Résolus'}
            </button>
          ))}
        </div>
      </div>

      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      {!data && !error && <p className="text-ink-500">Chargement…</p>}

      {data?.data.length === 0 && (
        <p className="text-ink-600">Aucun litige {status === 'open' ? 'ouvert' : 'résolu'}.</p>
      )}

      <div className="space-y-4">
        {data?.data.map((d) => (
          <article
            key={d.id}
            onClick={() => viewDetail(d.id)}
            className={`cursor-pointer rounded-md border bg-white p-6 ${
              selected === d.id ? 'border-brand-600' : 'border-slate-200 hover:border-slate-300'
            }`}
          >
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h3 className="font-semibold text-ink-900">{d.groupName} — Cycle {d.cycleNumber}</h3>
              <span className="text-xs text-ink-500">{ts(d.openedAt)}</span>
            </div>
            <p className="mt-1 text-sm text-ink-600">
              Bénéficiaire : {d.recipientName} · Versé {fcfa(d.amount)} / {fcfa(d.expectedAmount)}
            </p>
            <p className="mt-1 text-sm text-ink-600">
              Ouvert par {d.openedByName}{d.reason ? ` — « ${d.reason} »` : ''}
            </p>
            {d.resolutionType && (
              <p className="mt-1 text-sm font-medium text-green-700">
                Résolu : {RESOLUTION_TYPES.find((r) => r.value === d.resolutionType)?.label ?? d.resolutionType}
              </p>
            )}
          </article>
        ))}
      </div>

      {selected && detail && status === 'open' && (
        <DisputeDetailPanel detail={detail} ts={ts} onResolve={resolve} />
      )}

      {selected && detail && status !== 'open' && (
        <ResolvedDetail detail={detail} ts={ts} />
      )}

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

function DisputeDetailPanel({ detail, ts, onResolve }) {
  const [resType, setResType] = useState('')
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)

  const d = detail
  const s = d.summary

  async function handle(e) {
    e.preventDefault()
    setBusy(true)
    await onResolve(s.id, resType, note)
    setBusy(false)
  }

  return (
    <section className="rounded-md border border-brand-200 bg-brand-50 p-6 space-y-4">
      <h2 className="text-lg font-semibold text-ink-900">Détail du litige</h2>

      {d.recipientComment && (
        <div>
          <p className="text-sm font-medium text-ink-800">Commentaire du bénéficiaire</p>
          <p className="mt-1 text-sm text-ink-600">« {d.recipientComment} »</p>
        </div>
      )}

      {d.witnessDisputes?.length > 0 && (
        <div>
          <p className="text-sm font-medium text-ink-800">Contestations des témoins</p>
          {d.witnessDisputes.map((w, i) => (
            <p key={i} className="mt-1 text-sm text-ink-600">{w.memberName} : « {w.comment} »</p>
          ))}
        </div>
      )}

      {d.statements?.length > 0 && (
        <div>
          <p className="text-sm font-medium text-ink-800">Déclarations</p>
          {d.statements.map((st, i) => (
            <div key={i} className="mt-2">
              <p className="text-sm text-ink-600">
                {st.memberName} · {ts(st.submittedAt)}
              </p>
              <p className="text-sm text-ink-800">« {st.statement} »</p>
            </div>
          ))}
        </div>
      )}

      <form onSubmit={handle} className="space-y-4 border-t border-brand-200 pt-4">
        <label className="block">
          <span className="text-sm font-medium text-ink-800">Résolution</span>
          <select
            value={resType}
            onChange={(e) => setResType(e.target.value)}
            className="mt-1 h-10 w-full rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
          >
            <option value="">— Choisir —</option>
            {RESOLUTION_TYPES.map((r) => (
              <option key={r.value} value={r.value}>{r.label}</option>
            ))}
          </select>
        </label>
        <label className="block">
          <span className="text-sm font-medium text-ink-800">Note</span>
          <textarea
            value={note}
            onChange={(e) => setNote(e.target.value)}
            maxLength={2000}
            rows={3}
            className="mt-1 w-full rounded-md border border-slate-300 bg-white px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
          />
        </label>
        <Button type="submit" disabled={busy || !resType}>
          {busy ? 'Résolution…' : 'Résoudre le litige'}
        </Button>
      </form>
    </section>
  )
}

function ResolvedDetail({ detail, ts }) {
  const d = detail
  return (
    <section className="rounded-md border border-slate-200 bg-white p-6 space-y-4">
      <h2 className="text-lg font-semibold text-ink-900">Détail du litige</h2>
      {d.recipientComment && <p className="text-sm text-ink-600">Bénéficiaire : « {d.recipientComment} »</p>}
      {d.statements?.map((st, i) => (
        <p key={i} className="text-sm text-ink-600">{st.memberName} ({ts(st.submittedAt)}) : « {st.statement} »</p>
      ))}
      {d.resolutionNote && <p className="text-sm font-medium text-ink-800">Note de résolution : « {d.resolutionNote} »</p>}
      {d.resolvedAt && <p className="text-xs text-ink-500">Résolu le {ts(d.resolvedAt)}</p>}
    </section>
  )
}
