import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAdminAuth } from '../auth/AdminAuthContext'
import { api } from '../lib/api'
import { messageOf } from '../lib/errors'
import AdminShell from '../AdminShell'
import { Notice } from '../ui'

export default function AdminDashboard() {
  const { admin } = useAdminAuth()
  const [stats, setStats] = useState(null)
  const [error, setError] = useState(null)

  const load = useCallback(async () => {
    try {
      const [groups, disputes, flags] = await Promise.all([
        api('/admin/groups/pending?page=1&size=1'),
        api('/admin/disputes?status=open&page=1&size=1'),
        api('/admin/flags?status=open&page=1&size=1'),
      ])
      setStats({
        pendingGroups: groups.totalElements,
        openDisputes: disputes.totalElements,
        openFlags: flags.totalElements,
      })
    } catch (e) {
      setError(messageOf(e))
    }
  }, [])

  useEffect(() => { load() }, [load])

  return (
    <AdminShell>
      {error && <Notice>{error}</Notice>}
      <section>
        <h1 className="text-2xl font-semibold text-ink-900">Bonjour, {admin?.fullName}</h1>
        <p className="mt-1 text-ink-600">{admin?.role === 'SUPER_ADMIN' ? 'Super administrateur' : 'Administrateur'}</p>
      </section>

      {stats && (
        <section className="grid gap-6 sm:grid-cols-3">
          <StatCard to="/admin/groups" label="Groupes en attente" value={stats.pendingGroups} />
          <StatCard to="/admin/disputes" label="Litiges ouverts" value={stats.openDisputes} />
          <StatCard to="/admin/flags" label="Anomalies ouvertes" value={stats.openFlags} />
        </section>
      )}
    </AdminShell>
  )
}

function StatCard({ to, label, value }) {
  return (
    <Link to={to} className="rounded-md border border-slate-200 bg-white p-6 hover:border-slate-300">
      <p className="text-3xl font-bold text-ink-900">{value}</p>
      <p className="mt-1 text-sm text-ink-600">{label}</p>
    </Link>
  )
}
