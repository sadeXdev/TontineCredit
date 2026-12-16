import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import AdminShell from '../AdminShell'
import { Button, Notice } from '../ui'

export default function AdminAuditLog() {
  const [data, setData] = useState(null)
  const [page, setPage] = useState(1)
  const [error, setError] = useState(null)

  const load = useCallback(async () => {
    try {
      setData(await api(`/admin/audit-log?page=${page}&size=20`))
    } catch (e) { setError(messageOf(e)) }
  }, [page])

  useEffect(() => { load() }, [load])

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : ''

  return (
    <AdminShell>
      <h1 className="text-2xl font-semibold text-ink-900">Journal d'audit</h1>

      {error && <Notice>{error}</Notice>}

      {!data && !error && <p className="text-ink-500">Chargement…</p>}

      {data?.data.length === 0 && (
        <p className="text-ink-600">Aucune entrée dans le journal.</p>
      )}

      {data?.data.length > 0 && (
        <table className="w-full text-left text-sm">
          <thead className="bg-ink-50 text-xs uppercase tracking-wide text-ink-600">
            <tr>
              <th className="px-4 py-3 font-medium">Date</th>
              <th className="px-4 py-3 font-medium">Action</th>
              <th className="px-4 py-3 font-medium">Cible</th>
              <th className="px-4 py-3 font-medium">Détail</th>
              <th className="px-4 py-3 font-medium">IP</th>
            </tr>
          </thead>
          <tbody className="bg-white">
            {data.data.map((e) => (
              <tr key={e.id} className="border-b border-slate-100">
                <td className="px-4 py-3 whitespace-nowrap">{ts(e.performedAt)}</td>
                <td className="px-4 py-3 font-mono text-xs">{e.action}</td>
                <td className="px-4 py-3">{e.targetType ?? '—'}</td>
                <td className="max-w-xs truncate px-4 py-3">{e.detail ?? '—'}</td>
                <td className="px-4 py-3 font-mono text-xs">{e.ipAddress ?? '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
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
