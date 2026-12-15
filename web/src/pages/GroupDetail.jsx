import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import { CYCLE_STATUS, FREQUENCY, GROUP_STATUS, ROLE, dateFr, fcfa } from '../lib/format'
import Shell from '../Shell'
import { Button, Notice, PhoneField } from '../ui'

const MEMBER_STATUS = { accepted: 'Accepté', invited: 'Invité', declined: 'Refusé' }
const H2 = 'text-sm font-medium uppercase tracking-wide text-ink-500'

export default function GroupDetail() {
  const { id } = useParams()
  const [group, setGroup] = useState(null)
  const [members, setMembers] = useState([])
  const [waiting, setWaiting] = useState([])
  const [rotation, setRotation] = useState(null)
  const [vouching, setVouching] = useState(null)
  const [cycles, setCycles] = useState([])
  const [error, setError] = useState(null)

  const load = useCallback(async () => {
    try {
      const groups = await api('/groups')
      const g = groups.find((x) => x.id === id)
      setGroup(g ?? null)
      if (!g) return
      setMembers(await api(`/groups/${id}/members`))
      setRotation(await api(`/groups/${id}/rotation`))
      setVouching(await api(`/groups/${id}/vouching`))
      if (g.myRole === 'manager' && g.status === 'pending') {
        setWaiting(await api(`/groups/${id}/invitations/pending`))
      }
      if (g.status !== 'pending') setCycles(await api(`/groups/${id}/cycles`))
    } catch (e) {
      setError(messageOf(e))
    }
  }, [id])

  useEffect(() => {
    load()
  }, [load])

  const isManager = group?.myRole === 'manager'
  const pending = group?.status === 'pending'
  const accepted = members.filter((m) => m.status === 'accepted')

  return (
    <Shell>
      <Link to="/" className="text-sm text-brand-600 hover:underline">← Retour</Link>
      {error && <Notice>{error}</Notice>}
      {!group && !error && <p className="text-ink-500">Chargement…</p>}
      {group && (
        <>
          <section>
            <h1 className="text-2xl font-semibold text-ink-900">{group.name}</h1>
            <p className="mt-1 text-ink-600">
              {ROLE[group.myRole]} · {GROUP_STATUS[group.status] ?? group.status}
            </p>
            <p className="mt-4 text-ink-800">
              {fcfa(group.contributionAmount)} · {FREQUENCY[group.frequency]}
            </p>
            <p className="mt-1 text-sm text-ink-600">
              {group.acceptedMembers} / {group.maxMembers} membres
            </p>
          </section>

          <MembersSection members={members} />

          {isManager && pending && (
            <InviteSection groupId={id} waiting={waiting} onChange={load} />
          )}
          {isManager && pending && (
            <RolesSection groupId={id} accepted={accepted} onChange={load} />
          )}

          {rotation && (
            <RotationSection
              groupId={id}
              rotation={rotation}
              accepted={accepted}
              editable={isManager && pending}
              onChange={load}
            />
          )}

          {isManager && pending && (
            <ActivationSection
              groupId={id}
              accepted={accepted}
              rotation={rotation}
              vouching={vouching}
              onChange={load}
            />
          )}

          {cycles.length > 0 && <CyclesSection groupId={id} cycles={cycles} />}
        </>
      )}
    </Shell>
  )
}

function MembersSection({ members }) {
  return (
    <section>
      <h2 className={H2}>Membres</h2>
      <table className="mt-4 w-full text-left text-sm">
        <thead className="bg-ink-50 text-xs uppercase tracking-wide text-ink-600">
          <tr>
            <th className="px-4 py-3 font-medium">Nom</th>
            <th className="px-4 py-3 font-medium">Rôle</th>
            <th className="px-4 py-3 font-medium">Statut</th>
          </tr>
        </thead>
        <tbody className="bg-white">
          {members.map((m) => (
            <tr key={m.memberId} className="border-b border-slate-100">
              <td className="px-4 py-3">{m.fullName}</td>
              <td className="px-4 py-3">{ROLE[m.role] ?? m.role}</td>
              <td className="px-4 py-3">{MEMBER_STATUS[m.status] ?? m.status}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}

function InviteSection({ groupId, waiting, onChange }) {
  const [phone, setPhone] = useState('')
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  async function invite(e) {
    e.preventDefault()
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      const res = await api(`/groups/${groupId}/invitations`, {
        method: 'POST',
        body: { phoneNumber: `+235${phone}` },
      })
      setInfo(res?.message ?? 'Invitation envoyée.')
      setPhone('')
      await onChange()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  async function cancel(invitationId) {
    setError(null)
    try {
      await api(`/groups/${groupId}/invitations/pending/${invitationId}`, { method: 'DELETE' })
      await onChange()
    } catch (err) {
      setError(messageOf(err))
    }
  }

  return (
    <section className="max-w-md space-y-4">
      <h2 className={H2}>Inviter un membre</h2>
      <form onSubmit={invite} className="space-y-4">
        <PhoneField label="Téléphone de la personne" value={phone} onChange={setPhone} />
        {error && <Notice>{error}</Notice>}
        {info && <Notice kind="ok">{info}</Notice>}
        <Button type="submit" disabled={busy || phone.length !== 8}>
          {busy ? 'Envoi…' : 'Envoyer l’invitation'}
        </Button>
      </form>
      {waiting.length > 0 && (
        <div>
          <h3 className="text-sm font-medium text-ink-800">En attente d’inscription</h3>
          <ul className="mt-2 space-y-2 text-sm text-ink-600">
            {waiting.map((w) => (
              <li key={w.id} className="flex items-center justify-between">
                <span className="font-mono">{w.maskedPhone}</span>
                <button onClick={() => cancel(w.id)} className="text-red-600 hover:underline">
                  Annuler
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  )
}

function RolesSection({ groupId, accepted, onChange }) {
  const current = (role) => accepted.find((m) => m.role === role)?.memberId ?? ''
  const [treasurer, setTreasurer] = useState(current('treasurer'))
  const [secretary, setSecretary] = useState(current('secretary'))
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  const candidates = accepted.filter((m) => m.role !== 'manager')

  async function save(e) {
    e.preventDefault()
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      await api(`/groups/${groupId}/roles`, {
        method: 'PUT',
        body: { treasurerId: treasurer || null, secretaryId: secretary || null },
      })
      setInfo('Rôles enregistrés.')
      await onChange()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  const select = (label, value, setValue) => (
    <label className="block">
      <span className="text-sm font-medium text-ink-800">{label}</span>
      <select
        value={value}
        onChange={(e) => setValue(e.target.value)}
        className="mt-1 h-10 w-full rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
      >
        <option value="">— Choisir —</option>
        {candidates.map((m) => (
          <option key={m.memberId} value={m.memberId}>{m.fullName}</option>
        ))}
      </select>
    </label>
  )

  return (
    <section className="max-w-md space-y-4">
      <h2 className={H2}>Trésorier et secrétaire</h2>
      <p className="text-sm text-ink-600">Trois personnes différentes : vous, un trésorier et un secrétaire.</p>
      <form onSubmit={save} className="space-y-4">
        {select('Trésorier', treasurer, setTreasurer)}
        {select('Secrétaire', secretary, setSecretary)}
        {error && <Notice>{error}</Notice>}
        {info && <Notice kind="ok">{info}</Notice>}
        <Button type="submit" disabled={busy || candidates.length === 0}>
          {busy ? 'Enregistrement…' : 'Enregistrer les rôles'}
        </Button>
      </form>
    </section>
  )
}

function RotationSection({ groupId, rotation, accepted, editable, onChange }) {
  // Saved order if there is one, otherwise the accepted members as they come
  const initial =
    rotation.order.length > 0
      ? rotation.order.map((o) => ({ memberId: o.memberId, fullName: o.fullName }))
      : accepted.map((m) => ({ memberId: m.memberId, fullName: m.fullName }))
  const [order, setOrder] = useState(initial)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  // Keep in step when members accept or the order is saved
  useEffect(() => {
    setOrder(initial)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rotation, accepted.length])

  function move(index, delta) {
    const next = [...order]
    const target = index + delta
    if (target < 0 || target >= next.length) return
    ;[next[index], next[target]] = [next[target], next[index]]
    setOrder(next)
  }

  async function save(body) {
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      await api(`/groups/${groupId}/rotation`, { method: 'PUT', body })
      setInfo('Ordre enregistré.')
      await onChange()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="max-w-md space-y-4">
      <h2 className={H2}>Ordre de passage de la cagnotte</h2>
      {!rotation.complete && (
        <p className="text-sm text-ink-600">L’ordre n’est pas encore fixé.</p>
      )}
      <ol className="space-y-2">
        {order.map((o, i) => (
          <li key={o.memberId} className="flex items-center gap-3 rounded-md border border-slate-200 bg-white px-4 py-2">
            <span className="w-6 font-mono text-ink-500">{i + 1}</span>
            <span className="flex-1">{o.fullName}</span>
            {editable && (
              <span className="flex gap-1">
                <button onClick={() => move(i, -1)} disabled={i === 0} className="px-2 text-ink-600 disabled:opacity-30" aria-label="Monter">↑</button>
                <button onClick={() => move(i, 1)} disabled={i === order.length - 1} className="px-2 text-ink-600 disabled:opacity-30" aria-label="Descendre">↓</button>
              </span>
            )}
          </li>
        ))}
      </ol>
      {editable && (
        <div className="space-y-4">
          {error && <Notice>{error}</Notice>}
          {info && <Notice kind="ok">{info}</Notice>}
          <div className="flex gap-3">
            <Button disabled={busy || order.length < 3} onClick={() => save({ memberIds: order.map((o) => o.memberId) })}>
              Enregistrer l’ordre
            </Button>
            <Button variant="secondary" disabled={busy || order.length < 3} onClick={() => save({ random: true })}>
              Tirage au sort
            </Button>
          </div>
        </div>
      )}
    </section>
  )
}

function ActivationSection({ groupId, accepted, rotation, vouching, onChange }) {
  const today = new Date()
  const iso = (d) => d.toISOString().slice(0, 10)
  const plus = (n) => iso(new Date(today.getTime() + n * 86400000))
  const [date, setDate] = useState(plus(7))
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  const checks = [
    ['Au moins 3 membres ont accepté', accepted.length >= 3],
    ['Trésorier et secrétaire désignés', accepted.some((m) => m.role === 'treasurer') && accepted.some((m) => m.role === 'secretary')],
    ['Ordre de passage complet', !!rotation?.complete],
    ['Approuvé par un administrateur ou un garant', !!vouching?.groupVouching],
  ]
  const ready = checks.every(([, ok]) => ok)

  async function activate() {
    setError(null)
    setBusy(true)
    try {
      await api(`/groups/${groupId}/activate`, { method: 'POST', body: { firstCycleDate: date } })
      await onChange()
    } catch (err) {
      setError(messageOf(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="max-w-md space-y-4">
      <h2 className={H2}>Activer le groupe</h2>
      <ul className="space-y-1 text-sm">
        {checks.map(([label, ok]) => (
          <li key={label} className={ok ? 'text-green-700' : 'text-ink-500'}>
            {ok ? '✓' : '○'} {label}
          </li>
        ))}
      </ul>
      <label className="block">
        <span className="text-sm font-medium text-ink-800">Date du premier cycle</span>
        <input
          type="date"
          value={date}
          min={plus(0)}
          max={plus(90)}
          onChange={(e) => setDate(e.target.value)}
          className="mt-1 h-10 w-full rounded-md border border-slate-300 bg-white px-3 focus:outline-none focus:ring-2 focus:ring-brand-500"
        />
      </label>
      {error && <Notice>{error}</Notice>}
      <Button disabled={busy || !ready} onClick={activate}>
        {busy ? 'Activation…' : 'Activer le groupe'}
      </Button>
    </section>
  )
}

function CyclesSection({ groupId, cycles }) {
  return (
    <section>
      <h2 className={H2}>Cycles</h2>
      <table className="mt-4 w-full text-left text-sm">
        <thead className="bg-ink-50 text-xs uppercase tracking-wide text-ink-600">
          <tr>
            <th className="px-4 py-3 font-medium">N°</th>
            <th className="px-4 py-3 font-medium">Bénéficiaire</th>
            <th className="px-4 py-3 font-medium">Échéance</th>
            <th className="px-4 py-3 text-right font-medium">Cagnotte</th>
            <th className="px-4 py-3 font-medium">Statut</th>
          </tr>
        </thead>
        <tbody className="bg-white">
          {cycles.map((c) => (
            <tr key={c.cycleNumber} className="border-b border-slate-100">
              <td className="px-4 py-3 font-mono">
                <Link to={`/groups/${groupId}/cycles/${c.cycleNumber}`} className="font-medium text-brand-600 hover:underline">
                  {c.cycleNumber}
                </Link>
              </td>
              <td className="px-4 py-3">{c.beneficiaryName}</td>
              <td className="px-4 py-3">{dateFr(c.dueDate)}</td>
              <td className="px-4 py-3 text-right font-mono">{fcfa(c.potAmount)}</td>
              <td className="px-4 py-3">{CYCLE_STATUS[c.status] ?? c.status}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}