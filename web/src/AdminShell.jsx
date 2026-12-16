import { Link, useLocation } from 'react-router-dom'
import { useAdminAuth } from './auth/AdminAuthContext'
import { Button } from './ui'

const NAV = [
  { to: '/admin', label: 'Tableau de bord' },
  { to: '/admin/groups', label: 'Groupes' },
  { to: '/admin/disputes', label: 'Litiges' },
  { to: '/admin/flags', label: 'Anomalies' },
  { to: '/admin/mfis', label: 'Institutions' },
]

const SUPER_NAV = [
  { to: '/admin/admins', label: 'Administrateurs' },
  { to: '/admin/settings', label: 'Paramètres' },
  { to: '/admin/audit-log', label: 'Journal' },
]

export default function AdminShell({ children }) {
  const { admin, logout } = useAdminAuth()
  const { pathname } = useLocation()
  const isSuperAdmin = admin?.role === 'SUPER_ADMIN'
  const links = isSuperAdmin ? [...NAV, ...SUPER_NAV] : NAV

  return (
    <div className="min-h-screen">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4">
          <span className="font-semibold text-ink-900">TontineCredit · Admin</span>
          <div className="flex items-center gap-4">
            <span className="text-sm text-ink-600">{admin?.fullName}</span>
            <Button variant="secondary" onClick={logout}>Déconnexion</Button>
          </div>
        </div>
      </header>
      <nav className="border-b border-slate-100 bg-white">
        <div className="mx-auto flex max-w-6xl gap-1 overflow-x-auto px-4">
          {links.map((l) => (
            <Link
              key={l.to}
              to={l.to}
              className={`whitespace-nowrap px-3 py-2 text-sm font-medium ${
                pathname === l.to ? 'border-b-2 border-brand-600 text-brand-600' : 'text-ink-600 hover:text-ink-900'
              }`}
            >
              {l.label}
            </Link>
          ))}
        </div>
      </nav>
      <main className="mx-auto max-w-6xl space-y-12 px-4 py-12">{children}</main>
    </div>
  )
}
