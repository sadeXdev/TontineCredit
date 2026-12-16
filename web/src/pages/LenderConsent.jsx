import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import Shell from '../Shell'
import { Button, Notice } from '../ui'

export default function LenderConsent() {
  const [consent, setConsent] = useState(null)
  const [log, setLog] = useState(null)
  const [page, setPage] = useState(1)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      const [c, l] = await Promise.all([
        api('/members/me/lender-consent'),
        api(`/members/me/lender-access-log?page=${page}&size=20`),
      ])
      setConsent(c)
      setLog(l)
    } catch (e) {
      setError(messageOf(e))
    }
  }, [page])

  useEffect(() => { load() }, [load])

  async function toggle() {
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      const c = await api('/members/me/lender-consent', {
        method: 'PUT',
        body: { enabled: !consent.enabled },
      })
      setConsent(c)
      setInfo(c.enabled ? 'Partage activé.' : 'Partage désactivé.')
    } catch (e) {
      setError(messageOf(e))
    } finally {
      setBusy(false)
    }
  }

  const ts = (iso) => iso ? new Date(iso).toLocaleString('fr-FR') : '—'

  return (
    <Shell>
      <Link to="/" className="text-sm text-brand-600 hover:underline">← Retour</Link>
      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      <section>
        <h1 className="text-2xl font-semibold text-ink-900">Partage avec les prêteurs</h1>
        <p className="mt-2 text-sm text-ink-600">
          Autorisez ou bloquez l'accès des institutions financières à votre score de crédit.
        </p>
        {consent && (
          <div className="mt-6 flex items-center gap-4">
            <span className={`text-lg font-medium ${consent.enabled ? 'text-green-700' : 'text-ink-500'}`}>
              {consent.enabled ? 'Partage activé' : 'Partage désactivé'}
            </span>
            <Button variant={consent.enabled ? 'secondary' : 'primary'} onClick={toggle} disabled={busy}>
              {consent.enabled ? 'Désactiver' : 'Activer'}
            </Button>
          </div>
        )}
      </section>

      <section>
        <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Journal d'accès</h2>
        {!log || log.data.length === 0 ? (
          <p className="mt-4 text-ink-600">Aucun accès enregistré.</p>
        ) : (
          <>
            <table className="mt-4 w-full text-left text-sm">
              <thead className="bg-ink-50 text-xs uppercase tracking-wide text-ink-600">
                <tr>
                  <th className="px-4 py-3 font-medium">Institution</th>
                  <th className="px-4 py-3 font-medium">Motif</th>
                  <th className="px-4 py-3 font-medium">Date</th>
                  <th className="px-4 py-3 font-medium">Score visible</th>
                </tr>
              </thead>
              <tbody className="bg-white">
                {log.data.map((e, i) => (
                  <tr key={i} className="border-b border-slate-100">
                    <td className="px-4 py-3">{e.institutionName}</td>
                    <td className="px-4 py-3">{e.purpose}</td>
                    <td className="px-4 py-3">{ts(e.viewedAt)}</td>
                    <td className="px-4 py-3">{e.scoreVisible ? 'Oui' : 'Non'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {log.totalPages > 1 && (
              <div className="mt-4 flex gap-3">
                <Button variant="secondary" disabled={page <= 1} onClick={() => setPage(page - 1)}>
                  Précédent
                </Button>
                <span className="flex items-center text-sm text-ink-600">
                  {page} / {log.totalPages}
                </span>
                <Button variant="secondary" disabled={page >= log.totalPages} onClick={() => setPage(page + 1)}>
                  Suivant
                </Button>
              </div>
            )}
          </>
        )}
      </section>
    </Shell>
  )
}
