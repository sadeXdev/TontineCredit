import { useCallback, useEffect, useState } from 'react'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import AdminShell from '../AdminShell'
import { Button, Notice } from '../ui'

export default function AdminSettings() {
  const [groupVerification, setGroupVerification] = useState(null)
  const [error, setError] = useState(null)
  const [info, setInfo] = useState(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      const res = await api('/admin/settings/group-verification')
      setGroupVerification(res.enabled)
    } catch (e) { setError(messageOf(e)) }
  }, [])

  useEffect(() => { load() }, [load])

  async function toggle() {
    setError(null)
    setInfo(null)
    setBusy(true)
    try {
      const res = await api('/admin/settings/group-verification', {
        method: 'PUT',
        body: { enabled: !groupVerification },
      })
      setGroupVerification(res.enabled)
      setInfo(res.enabled ? 'Vérification des groupes activée.' : 'Vérification des groupes désactivée.')
    } catch (e) { setError(messageOf(e)) } finally { setBusy(false) }
  }

  return (
    <AdminShell>
      <h1 className="text-2xl font-semibold text-ink-900">Paramètres</h1>

      {error && <Notice>{error}</Notice>}
      {info && <Notice kind="ok">{info}</Notice>}

      <section className="max-w-md space-y-4">
        <h2 className="text-sm font-medium uppercase tracking-wide text-ink-500">Vérification des groupes</h2>
        <p className="text-sm text-ink-600">
          Lorsque cette option est activée, les nouveaux groupes doivent être approuvés par un administrateur
          avant de pouvoir être activés par leur manager.
        </p>
        {groupVerification !== null && (
          <div className="flex items-center gap-4">
            <span className={`text-lg font-medium ${groupVerification ? 'text-green-700' : 'text-ink-500'}`}>
              {groupVerification ? 'Activée' : 'Désactivée'}
            </span>
            <Button variant={groupVerification ? 'secondary' : 'primary'} onClick={toggle} disabled={busy}>
              {groupVerification ? 'Désactiver' : 'Activer'}
            </Button>
          </div>
        )}
      </section>
    </AdminShell>
  )
}
