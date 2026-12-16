import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { FACTOR, FREQUENCY, GROUP_STATUS, ROLE, fcfa, scoreColor } from '../lib/format'
import Shell from '../Shell'
import { Button, Notice } from '../ui'

export default function Home() {
  const [score, setScore] = useState(null)
  const [groups, setGroups] = useState(null)
  const [invitations, setInvitations] = useState([])
const [awaiting, setAwaiting] = useState([])
  const [payoutTasks, setPayoutTasks] = useState([])
  const [swapTasks, setSwapTasks] = useState([])
  const [error, setError] = useState(null)

  const load = useCallback(async () => {
    try {
      const [s, g, inv, aw, pt, st] = await Promise.all([
        api('/members/me/score?lang=fr'),
        api('/groups'),
        api('/groups/invitations'),
        api('/contributions/awaiting-my-confirmation'),
        api('/payouts/awaiting-my-response'),
        api('/swaps/awaiting-my-response'),
      ])
      setScore(s)
      setGroups(g)
      setInvitations(inv)
      setAwaiting(aw)
      setPayoutTasks(pt)
      setSwapTasks(st)
    } catch (e) {
      setError(messageOf(e))
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  async function answer(groupId, accept) {
    setError(null)
    try {
      await api(`/groups/${groupId}/invitations/${accept ? 'accept' : 'decline'}`, { method: 'POST' })
      await load()
    } catch (e) {
      setError(messageOf(e))
    }
  }

  async function confirmPayment(p) {
    setError(null)
    try {
      await api(`/groups/${p.groupId}/cycles/${p.cycleNumber}/payments/${p.paymentId}/confirm`, { method: 'POST' })
      await load()
    } catch (e) {
      setError(messageOf(e))
    }
  }

  return (
    <Shell>
      {error && <Notice>{error}</Notice>}
      {!score && !error && <p className="text-ink-500">Chargement…</p>}
      {invitations.length > 0 && <InvitationsSection invitations={invitations} onAnswer={answer} />}
      {awaiting.length > 0 && (
        <section>
          <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">À confirmer</h2>
          <div className="mt-4 space-y-4">
            {awaiting.map((p) => (
              <article key={p.paymentId} className="flex flex-wrap items-center justify-between gap-4 rounded-md border border-slate-200 bg-white p-6">
                <p className="text-ink-800">
                  Votre trésorier a enregistré <span className="font-mono">{fcfa(p.amount)}</span> pour
                  « {p.groupName} », cycle {p.cycleNumber}. L’avez-vous bien versé ?
                </p>
                <Button onClick={() => confirmPayment(p)}>Oui, je confirme</Button>
              </article>
            ))}
          </div>
        </section>
      )}
      {payoutTasks.length > 0 && (
        <section>
          <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Versements à confirmer</h2>
          <div className="mt-4 space-y-4">
            {payoutTasks.map((p) => (
              <Link
                key={`${p.groupId}-${p.cycleNumber}`}
                to={`/groups/${p.groupId}/cycles/${p.cycleNumber}`}
                className="block rounded-md border border-slate-200 bg-white p-6 hover:border-slate-300"
              >
                <p className="text-ink-800">
                  {p.type === 'recipient' ? 'Confirmez la réception' : 'Confirmez en tant que témoin'} de{' '}
                  <span className="font-mono">{fcfa(p.amount)}</span> pour « {p.groupName} », cycle {p.cycleNumber}.
                </p>
              </Link>
            ))}
          </div>
        </section>
      )}
      {swapTasks.length > 0 && (
        <section>
          <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Échanges en attente</h2>
          <div className="mt-4 space-y-4">
            {swapTasks.map((s) => (
              <article key={s.id} className="rounded-md border border-slate-200 bg-white p-6">
                <p className="text-ink-800">
                  Échange proposé : cycle {s.cycleNumberA} ({s.memberAName}) ↔ cycle {s.cycleNumberB} ({s.memberBName})
                </p>
                <p className="mt-1 text-sm text-ink-600">« {s.reason} »</p>
                <p className="mt-2 text-xs text-ink-500">Répondez depuis la page du groupe concerné.</p>
              </article>
            ))}
          </div>
        </section>
      )}
      {score && <ScoreSection score={score} />}
      <section>
        <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Mon compte</h2>
        <div className="mt-4 flex flex-wrap gap-4">
          <Link to="/score-reports" className="rounded-md border border-slate-200 bg-white px-6 py-3 text-sm font-medium text-brand-600 hover:border-slate-300">
            Rapports de score
          </Link>
          <Link to="/lender-consent" className="rounded-md border border-slate-200 bg-white px-6 py-3 text-sm font-medium text-brand-600 hover:border-slate-300">
            Partage prêteurs
          </Link>
        </div>
      </section>
      {groups && <GroupsSection groups={groups} />}
    </Shell>
  )
}

function InvitationsSection({ invitations, onAnswer }) {
  return (
    <section>
      <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Invitations</h2>
      <div className="mt-4 space-y-4">
        {invitations.map((i) => (
          <article key={i.groupId} className="rounded-md border border-slate-200 bg-white p-6">
            <h3 className="text-xl font-semibold text-ink-900">{i.groupName}</h3>
            <p className="mt-1 text-sm text-ink-600">Invité par {i.managerName}</p>
            <p className="mt-2 text-ink-800">
              {fcfa(i.contributionAmount)} · {FREQUENCY[i.frequency]} · {i.maxMembers} membres au maximum
            </p>
            <div className="mt-4 flex gap-3">
              <Button onClick={() => onAnswer(i.groupId, true)}>Accepter</Button>
              <Button variant="secondary" onClick={() => onAnswer(i.groupId, false)}>Refuser</Button>
            </div>
          </article>
        ))}
      </div>
    </section>
  )
}

function ScoreSection({ score }) {
  return (
    <section>
      <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Votre score</h2>
      {score.score === null ? (
        <p className="mt-2 font-mono text-4xl font-bold text-ink-500">—</p>
      ) : (
        <p className={`mt-2 font-mono text-4xl font-bold ${scoreColor(score.score)}`}>{score.score}</p>
      )}
      <p className="mt-1 text-ink-600">
        {score.band ?? 'Provisoire'} · {score.qualifyingCycles} / {score.lenderMinCycles} cycles qualifiants
      </p>

      {score.factors.length > 0 && (
        <div className="mt-8 space-y-4">
          {score.factors.map((f) => (
            <div key={f.key}>
              <div className="flex justify-between text-sm">
                <span className="text-ink-800">{FACTOR[f.key] ?? f.key}</span>
                <span className="font-mono text-ink-600">{Math.round(f.value * 100)}/100</span>
              </div>
              <div className="mt-1 h-1.5 rounded bg-ink-100">
                <div className="h-1.5 rounded bg-brand-600" style={{ width: `${Math.round(f.value * 100)}%` }} />
              </div>
            </div>
          ))}
        </div>
      )}

      {score.tips.length > 0 && (
        <ul className="mt-8 space-y-2">
          {score.tips.map((t) => (
            <li key={t.key} className="text-ink-800">→ {t.text}</li>
          ))}
        </ul>
      )}
    </section>
  )
}

function GroupsSection({ groups }) {
  return (
    <section>
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Vos groupes</h2>
        <Link
          to="/groups/new"
          className="inline-flex h-10 items-center rounded-md bg-brand-600 px-4 font-medium text-white hover:bg-brand-500"
        >
          Créer un groupe
        </Link>
      </div>
      {groups.length === 0 ? (
        <p className="mt-4 text-ink-600">Vous n’êtes membre d’aucun groupe pour le moment.</p>
      ) : (
        <div className="mt-4 grid gap-6 sm:grid-cols-2">
          {groups.map((g) => (
            <Link
              key={g.id}
              to={`/groups/${g.id}`}
              className="block rounded-md border border-slate-200 bg-white p-6 hover:border-slate-300"
            >
              <h3 className="text-xl font-semibold text-ink-900">{g.name}</h3>
              <p className="mt-1 text-sm text-ink-600">
                {ROLE[g.myRole]} · {GROUP_STATUS[g.status] ?? g.status}
              </p>
              <p className="mt-4 text-ink-800">
                {fcfa(g.contributionAmount)} · {FREQUENCY[g.frequency]}
              </p>
              <p className="mt-1 text-sm text-ink-600">
                {g.acceptedMembers} / {g.maxMembers} membres
                {g.currentCycle != null && ` · cycle ${g.currentCycle} sur ${g.totalCycles}`}
              </p>
            </Link>
          ))}
        </div>
      )}
    </section>
  )
}