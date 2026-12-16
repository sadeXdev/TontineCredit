import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { CONTRIBUTION_STATUS, CYCLE_STATUS, PAYOUT_STATUS, dateFr, fcfa } from '../lib/format'
import Shell from '../Shell'
import { Button, Notice } from '../ui'

export default function CycleDetail() {
  const { id, n } = useParams()
  const { user } = useAuth()
  const [group, setGroup] = useState(null)
  const [members, setMembers] = useState([])
  const [cycle, setCycle] = useState(null)
  const [rows, setRows] = useState([])
  const [payout, setPayout] = useState(null)
  const [error, setError] = useState(null)

  const load = useCallback(async () => {
    try {
      const groups = await api('/groups')
      setGroup(groups.find((x) => x.id === id) ?? null)
      setMembers(await api(`/groups/${id}/members`))
      const cycles = await api(`/groups/${id}/cycles`)
      setCycle(cycles.find((c) => String(c.cycleNumber) === n) ?? null)
      setRows(await api(`/groups/${id}/cycles/${n}/contributions`))
      try { setPayout(await api(`/groups/${id}/cycles/${n}/payout`)) } catch { setPayout(null) }
    } catch (e) {
      setError(messageOf(e))
    }
  }, [id, n])

  useEffect(() => {
    load()
  }, [load])

  async function act(path) {
    setError(null)
    try {
      await api(path, { method: 'POST' })
      await load()
    } catch (e) {
      setError(messageOf(e))
    }
  }

  const treasurerId = members.find((m) => m.role === 'treasurer')?.memberId
  const managerId = members.find((m) => m.role === 'manager')?.memberId
  // The treasurer records everyone except himself; the manager records the treasurer
  const recorderFor = (row) => (row.memberId === treasurerId ? managerId : treasurerId)
  const active = cycle?.status === 'active'
  const base = `/groups/${id}/cycles/${n}`

  return (
    <Shell>
      <Link to={`/groups/${id}`} className="text-sm text-brand-600 hover:underline">
        ← {group?.name ?? 'Groupe'}
      </Link>
      {error && <Notice>{error}</Notice>}
      {!cycle && !error && <p className="text-ink-500">Chargement…</p>}
      {cycle && (
        <>
          <section>
            <h1 className="text-2xl font-semibold text-ink-900">Cycle {cycle.cycleNumber}</h1>
            <p className="mt-1 text-ink-600">
              {CYCLE_STATUS[cycle.status] ?? cycle.status} · échéance {dateFr(cycle.dueDate)}
            </p>
            <p className="mt-4 text-ink-800">
              Bénéficiaire : <span className="font-medium">{cycle.beneficiaryName}</span>
            </p>
            <p className="mt-1 font-mono text-ink-800">Cagnotte : {fcfa(cycle.potAmount)}</p>
          </section>

          <section className="space-y-6">
            <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Cotisations</h2>
            {rows.map((row) => {
              const remaining = Number(row.amountDue) - Number(row.paidAmount)
              const iRecord = recorderFor(row) === user.id
              return (
                <article key={row.memberId} className="rounded-md border border-slate-200 bg-white p-6">
                  <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <h3 className="text-lg font-semibold text-ink-900">
                      {row.fullName}
                      {row.memberId === user.id && <span className="ml-2 text-sm font-normal text-ink-500">(vous)</span>}
                    </h3>
                    <span className="text-sm text-ink-600">{CONTRIBUTION_STATUS[row.status] ?? row.status}</span>
                  </div>
                  <p className="mt-2 font-mono text-sm text-ink-800">
                    Versé {fcfa(row.paidAmount)} · confirmé {fcfa(row.confirmedAmount)} · dû {fcfa(row.amountDue)}
                  </p>

                  {row.payments.length > 0 && (
                    <ul className="mt-4 space-y-2 text-sm">
                      {row.payments.map((p) => (
                        <li key={p.id} className="flex flex-wrap items-center justify-between gap-2">
                          <span className={p.voided ? 'text-ink-500 line-through' : 'text-ink-800'}>
                            {fcfa(p.amount)} · {dateFr(p.paidDate)}
                            {p.voided ? ' · annulé' : p.memberConfirmed ? ' · confirmé' : ' · à confirmer'}
                          </span>
                          {!p.voided && !p.memberConfirmed && active && (
                            <span className="flex gap-3">
                              {row.memberId === user.id && (
                                <button
                                  onClick={() => act(`${base}/payments/${p.id}/confirm`)}
                                  className="font-medium text-brand-600 hover:underline"
                                >
                                  Confirmer
                                </button>
                              )}
                              {iRecord && (
                                <button
                                  onClick={() => act(`${base}/payments/${p.id}/void`)}
                                  className="text-red-600 hover:underline"
                                >
                                  Annuler
                                </button>
                              )}
                            </span>
                          )}
                        </li>
                      ))}
                    </ul>
                  )}

                  {iRecord && active && remaining > 0 && (
                    <RecordForm
                      remaining={remaining}
                      onRecord={async (amount) => {
                        setError(null)
                        try {
                          await api(`${base}/contributions`, {
                            method: 'POST',
                            body: { memberId: row.memberId, amount },
                          })
                          await load()
                        } catch (e) {
                          setError(messageOf(e))
                        }
                      }}
                    />
                  )}
                </article>
              )
            })}
          </section>

          <PayoutSection
            payout={payout}
            cycle={cycle}
            user={user}
            members={members}
            base={base}
            onAct={act}
            onLoad={load}
            setError={setError}
          />
        </>
      )}
    </Shell>
  )
}

function PayoutSection({ payout, cycle, user, members, base, onAct, onLoad, setError }) {
  const [amount, setAmount] = useState('')
  const [reason, setReason] = useState('')
  const [statement, setStatement] = useState('')
  const [busy, setBusy] = useState(false)

  const treasurerId = members.find((m) => m.role === 'treasurer')?.memberId
  const managerId = members.find((m) => m.role === 'manager')?.memberId
  const beneficiary = cycle?.beneficiaryName
  const canRecord = (cycle?.beneficiaryId === treasurerId ? managerId : treasurerId) === user.id
  const isBeneficiary = cycle?.beneficiaryId === user.id

  async function recordPayout(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await api(`${base}/payout`, {
        method: 'POST',
        body: { amount: Number(amount), distributionDate: null },
      })
      await onLoad()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  async function respond(type, confirmed) {
    setError(null)
    setBusy(true)
    try {
      await api(`${base}/payout/${type}-response`, {
        method: 'POST',
        body: { confirmed, reason: confirmed ? null : reason || null },
      })
      setReason('')
      await onLoad()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  async function submitStatement(e) {
    e.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await api(`${base}/payout/dispute/statement`, {
        method: 'POST',
        body: { statement },
      })
      setStatement('')
      await onLoad()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  const awaitingRecipient = payout?.status === 'awaiting_recipient'
  const awaitingQuorum = payout?.status === 'awaiting_quorum'

  return (
    <section className="space-y-4">
      <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Versement de la cagnotte</h2>

      {!payout && cycle?.status === 'active' && canRecord && (
        <form onSubmit={recordPayout} className="max-w-md space-y-4">
          <p className="text-sm text-ink-600">
            Enregistrez le versement de la cagnotte à {beneficiary}.
          </p>
          <label className="block">
            <span className="text-sm font-medium text-ink-800">Montant versé (FCFA)</span>
            <input
              type="number"
              min="1"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              className="mt-1 h-10 w-40 rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
            />
          </label>
          <Button type="submit" disabled={busy || !amount || Number(amount) <= 0}>
            {busy ? 'Enregistrement…' : 'Enregistrer le versement'}
          </Button>
        </form>
      )}

      {!payout && cycle?.status !== 'active' && (
        <p className="text-ink-600">Aucun versement enregistré pour ce cycle.</p>
      )}

      {payout && (
        <article className="rounded-md border border-slate-200 bg-white p-6 space-y-3">
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <h3 className="text-lg font-semibold text-ink-900">{payout.recipientName}</h3>
            <span className="text-sm text-ink-600">{PAYOUT_STATUS[payout.status] ?? payout.status}</span>
          </div>
          <p className="font-mono text-sm text-ink-800">
            Versé {fcfa(payout.amount)} · attendu {fcfa(payout.expectedAmount)}
          </p>
          <p className="text-sm text-ink-600">
            Confirmations : {payout.quorumConfirmed} / {payout.quorumRequired}
            {payout.disputes > 0 && ` · ${payout.disputes} contestation${payout.disputes > 1 ? 's' : ''}`}
          </p>
          <p className="text-sm text-ink-600">
            Bénéficiaire : {payout.recipientConfirmed ? 'a confirmé' : 'en attente'}
            {payout.recipientComment && ` — « ${payout.recipientComment} »`}
          </p>

          {!payout.recipientConfirmed && isBeneficiary && awaitingRecipient && (
            <div className="border-t border-slate-100 pt-4 space-y-3">
              <p className="text-sm font-medium text-ink-800">Avez-vous reçu ce versement ?</p>
              <div className="flex gap-3">
                <Button onClick={() => respond('recipient', true)} disabled={busy}>Oui, je confirme</Button>
                <Button variant="secondary" onClick={() => respond('recipient', false)} disabled={busy}>Non, je conteste</Button>
              </div>
            </div>
          )}

          {awaitingQuorum && !isBeneficiary && (
            <div className="border-t border-slate-100 pt-4 space-y-3">
              <p className="text-sm font-medium text-ink-800">Confirmez-vous ce versement en tant que témoin ?</p>
              <input
                type="text"
                placeholder="Raison du refus (si applicable)"
                value={reason}
                onChange={(e) => setReason(e.target.value)}
                className="h-10 w-full rounded-md border border-slate-300 bg-white px-3 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
              />
              <div className="flex gap-3">
                <Button onClick={() => respond('witness', true)} disabled={busy}>Confirmer</Button>
                <Button variant="secondary" onClick={() => respond('witness', false)} disabled={busy || !reason}>Contester</Button>
              </div>
            </div>
          )}

          {payout.status === 'disputed' && (
            <form onSubmit={submitStatement} className="border-t border-slate-100 pt-4 space-y-3">
              <p className="text-sm font-medium text-ink-800">Ajoutez votre déclaration au litige</p>
              <textarea
                value={statement}
                onChange={(e) => setStatement(e.target.value)}
                minLength={10}
                maxLength={2000}
                rows={3}
                className="w-full rounded-md border border-slate-300 bg-white px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500"
                placeholder="Décrivez la situation (10 à 2000 caractères)…"
              />
              <Button type="submit" disabled={busy || statement.length < 10}>
                Envoyer la déclaration
              </Button>
            </form>
          )}
        </article>
      )}
    </section>
  )
}

function RecordForm({ remaining, onRecord }) {
  const [amount, setAmount] = useState(String(remaining))
  const [busy, setBusy] = useState(false)

  async function submit(e) {
    e.preventDefault()
    setBusy(true)
    await onRecord(Number(amount))
    setBusy(false)
  }

  return (
    <form onSubmit={submit} className="mt-4 flex items-end gap-3 border-t border-slate-100 pt-4">
      <label className="block">
        <span className="text-sm font-medium text-ink-800">Montant reçu (FCFA)</span>
        <input
          type="number"
          min="1"
          max={remaining}
          value={amount}
          onChange={(e) => setAmount(e.target.value)}
          className="mt-1 h-10 w-40 rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
        />
      </label>
      <Button type="submit" disabled={busy || !amount || Number(amount) <= 0 || Number(amount) > remaining}>
        Enregistrer
      </Button>
    </form>
  )
}