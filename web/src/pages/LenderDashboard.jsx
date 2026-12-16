import { useState } from 'react'
import { useLenderAuth } from '../auth/LenderAuthContext'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import LenderShell from '../LenderShell'
import { Button, Field, Notice, PhoneField } from '../ui'

const PURPOSE_OPTIONS = [
  { value: 'personal_loan', label: 'Prêt personnel' },
  { value: 'business_loan', label: 'Prêt commercial' },
  { value: 'agricultural_loan', label: 'Prêt agricole' },
  { value: 'other', label: 'Autre' },
]

export default function LenderDashboard() {
  const { lender } = useLenderAuth()

  return (
    <LenderShell>
      <section>
        <h1 className="text-2xl font-semibold text-ink-900">{lender?.institutionName}</h1>
        <p className="mt-1 text-sm text-ink-600">
          {lender?.contactName} · {lender?.email} · Licence : {lender?.licenseNumber}
        </p>
        <p className="mt-1 text-sm text-ink-600">
          Statut : <span className="font-medium">{lender?.status === 'active' ? 'Actif' : lender?.status}</span>
        </p>
      </section>

      <LookupSection />
    </LenderShell>
  )
}

function LookupSection() {
  const [phone, setPhone] = useState('')
  const [purpose, setPurpose] = useState('personal_loan')
  const [loanRef, setLoanRef] = useState('')
  const [lookupId, setLookupId] = useState(null)
  const [code, setCode] = useState('')
  const [result, setResult] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function lookup(e) {
    e.preventDefault()
    setError(null)
    setResult(null)
    setLookupId(null)
    setBusy(true)
    try {
      const res = await api('/mfi/score-lookups', {
        method: 'POST',
        body: { phoneNumber: `+235${phone}`, purpose, loanReference: loanRef },
      })
      if (res.status === 'ready') {
        setResult(res.score)
      } else {
        setLookupId(res.lookupId)
      }
    } catch (err) { setError(messageOf(err)) } finally { setBusy(false) }
  }

  async function verify(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const res = await api(`/mfi/score-lookups/${lookupId}/verify`, {
        method: 'POST', body: { code },
      })
      if (res.status === 'ready') {
        setResult(res.score)
        setLookupId(null)
      }
    } catch (err) { setError(messageOf(err)) } finally { setBusy(false) }
  }

  function reset() {
    setPhone('')
    setLoanRef('')
    setCode('')
    setLookupId(null)
    setResult(null)
    setError(null)
  }

  return (
    <section className="space-y-6">
      <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Consultation de score</h2>

      {!lookupId && !result && (
        <form onSubmit={lookup} className="max-w-md space-y-4">
          <PhoneField label="Téléphone du membre" value={phone} onChange={setPhone} />
          <label className="block">
            <span className="text-sm font-medium text-ink-800">Motif</span>
            <select
              value={purpose}
              onChange={(e) => setPurpose(e.target.value)}
              className="mt-1 h-10 w-full rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
            >
              {PURPOSE_OPTIONS.map((o) => (
                <option key={o.value} value={o.value}>{o.label}</option>
              ))}
            </select>
          </label>
          <Field label="Référence du prêt" maxLength={60} value={loanRef} onChange={(e) => setLoanRef(e.target.value)} />
          {error && <Notice>{error}</Notice>}
          <Button type="submit" disabled={busy || phone.length !== 8 || !loanRef}>
            {busy ? 'Recherche…' : 'Consulter le score'}
          </Button>
        </form>
      )}

      {lookupId && !result && (
        <form onSubmit={verify} className="max-w-md space-y-4">
          <p className="text-sm text-ink-600">
            Un code de vérification a été envoyé au membre. Saisissez-le pour accéder au score.
          </p>
          <Field
            label="Code de vérification"
            inputMode="numeric"
            maxLength={6}
            value={code}
            onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
          />
          {error && <Notice>{error}</Notice>}
          <div className="flex gap-3">
            <Button type="submit" disabled={busy || code.length !== 6}>
              {busy ? 'Vérification…' : 'Vérifier'}
            </Button>
            <Button variant="secondary" onClick={reset}>Annuler</Button>
          </div>
        </form>
      )}

      {result && <ScoreResult score={result} onReset={reset} />}
    </section>
  )
}

function ScoreResult({ score, onReset }) {
  const riskColor = {
    low: 'text-green-700',
    medium: 'text-amber-600',
    high: 'text-red-600',
  }

  return (
    <div className="max-w-md space-y-4 rounded-md border border-slate-200 bg-white p-6">
      {score.visible ? (
        <>
          <div className="flex items-baseline justify-between">
            <p className="font-mono text-4xl font-bold text-ink-900">{score.score}</p>
            <span className={`text-lg font-medium ${riskColor[score.risk] ?? 'text-ink-600'}`}>
              {score.risk === 'low' ? 'Risque faible' : score.risk === 'medium' ? 'Risque moyen' : 'Risque élevé'}
            </span>
          </div>
          <p className="text-sm text-ink-600">
            Bande : {score.band} · Confiance : {score.confidence}
          </p>
          <p className="text-sm text-ink-600">
            Cycles qualifiants : {score.qualifyingCycles} / {score.requiredCycles}
          </p>
        </>
      ) : (
        <p className="text-ink-600">{score.message ?? 'Score non visible.'}</p>
      )}
      <Button variant="secondary" onClick={onReset}>Nouvelle recherche</Button>
    </div>
  )
}
