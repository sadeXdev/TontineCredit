import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, getAccessToken } from '../lib/api'
import { messageOf } from '../lib/errors'
import { dateFr } from '../lib/format'
import Shell from '../Shell'
import { Button, Notice } from '../ui'

export default function ScoreReports() {
  const [reports, setReports] = useState([])
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setReports(await api('/members/me/score-reports'))
    } catch (e) {
      setError(messageOf(e))
    }
  }, [])

  useEffect(() => { load() }, [load])

  async function generate() {
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      const r = await fetch('/api/v1/members/me/score-reports', {
        method: 'POST',
        headers: { Authorization: `Bearer ${getAccessToken()}` },
      })
      if (!r.ok) {
        const data = await r.json().catch(() => null)
        throw new Error(data?.message ?? 'Erreur lors de la génération.')
      }
      const blob = await r.blob()
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `score-report-${new Date().toISOString().slice(0, 10)}.pdf`
      a.click()
      URL.revokeObjectURL(url)
      setInfo('Rapport généré et téléchargé.')
      await load()
    } catch (e) {
      setError(e.message ?? messageOf(e))
    } finally {
      setBusy(false)
    }
  }

  async function revoke(id) {
    setError(null)
    setInfo(null)
    try {
      await api(`/members/me/score-reports/${id}`, { method: 'DELETE' })
      setInfo('Rapport révoqué.')
      await load()
    } catch (e) {
      setError(messageOf(e))
    }
  }

  return (
    <Shell>
      <Link to="/" className="text-sm text-brand-600 hover:underline">← Retour</Link>
      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      <section>
        <div className="flex items-center justify-between">
          <h1 className="text-2xl font-semibold text-ink-900">Rapports de score</h1>
          <Button onClick={generate} disabled={busy}>
            {busy ? 'Génération…' : 'Générer un rapport'}
          </Button>
        </div>
        <p className="mt-2 text-sm text-ink-600">
          Générez un rapport PDF partageable de votre score de crédit. Vous pouvez le révoquer à tout moment.
        </p>
      </section>

      <section>
        <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Vos rapports</h2>
        {reports.length === 0 ? (
          <p className="mt-4 text-ink-600">Aucun rapport généré.</p>
        ) : (
          <div className="mt-4 space-y-4">
            {reports.map((r) => (
              <article key={r.id} className="rounded-md border border-slate-200 bg-white p-6">
                <div className="flex flex-wrap items-baseline justify-between gap-2">
                  <p className="font-mono text-ink-900">Score : {r.printedScore}</p>
                  <span className={`text-sm ${r.revoked ? 'text-red-600' : r.expired ? 'text-ink-500' : 'text-green-700'}`}>
                    {r.revoked ? 'Révoqué' : r.expired ? 'Expiré' : 'Actif'}
                  </span>
                </div>
                <p className="mt-1 text-sm text-ink-600">
                  Émis le {dateFr(r.issuedAt?.slice(0, 10))} · expire le {dateFr(r.expiresAt?.slice(0, 10))}
                  {r.viewCount > 0 && ` · ${r.viewCount} consultation${r.viewCount > 1 ? 's' : ''}`}
                </p>
                {!r.revoked && !r.expired && (
                  <button onClick={() => revoke(r.id)} className="mt-2 text-sm text-red-600 hover:underline">
                    Révoquer
                  </button>
                )}
              </article>
            ))}
          </div>
        )}
      </section>
    </Shell>
  )
}

