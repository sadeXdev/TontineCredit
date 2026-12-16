import { useLenderAuth } from './auth/LenderAuthContext'
import { Button } from './ui'

export default function LenderShell({ children }) {
  const { lender, logout } = useLenderAuth()
  return (
    <div className="min-h-screen">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex h-16 max-w-4xl items-center justify-between px-4">
          <span className="font-semibold text-ink-900">TontineCredit · Prêteur</span>
          <div className="flex items-center gap-4">
            <span className="text-sm text-ink-600">{lender?.institutionName}</span>
            <Button variant="secondary" onClick={logout}>Déconnexion</Button>
          </div>
        </div>
      </header>
      <main className="mx-auto max-w-4xl space-y-12 px-4 py-12">{children}</main>
    </div>
  )
}
