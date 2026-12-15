export function Field({ label, hint, error, ...props }) {
  return (
    <label className="block">
      <span className="text-sm font-medium text-ink-800">{label}</span>
      <input
        {...props}
        className={`mt-1 h-10 w-full rounded-md border bg-white px-3 text-base focus:outline-none focus:ring-2 focus:ring-brand-500 ${
          error ? 'border-red-500' : 'border-slate-300'
        }`}
      />
      {error ? (
        <span className="mt-1 block text-sm text-red-600">{error}</span>
      ) : hint ? (
        <span className="mt-1 block text-sm text-ink-500">{hint}</span>
      ) : null}
    </label>
  )
}

export function PhoneField({ label = 'Téléphone', value, onChange, error }) {
  return (
    <label className="block">
      <span className="text-sm font-medium text-ink-800">{label}</span>
      <div
        className={`mt-1 flex h-10 overflow-hidden rounded-md border bg-white focus-within:ring-2 focus-within:ring-brand-500 ${
          error ? 'border-red-500' : 'border-slate-300'
        }`}
      >
        <span className="flex items-center border-r border-slate-300 bg-ink-50 px-3 text-ink-600">+235</span>
        <input
          value={value}
          onChange={(e) => onChange(e.target.value.replace(/\D/g, '').slice(0, 8))}
          inputMode="numeric"
          autoComplete="tel-national"
          placeholder="66000000"
          className="w-full px-3 text-base outline-none"
        />
      </div>
      {error && <span className="mt-1 block text-sm text-red-600">{error}</span>}
    </label>
  )
}

export function Button({ children, variant = 'primary', ...props }) {
  const styles =
    variant === 'primary'
      ? 'bg-brand-600 text-white hover:bg-brand-500 disabled:opacity-50'
      : 'border border-slate-300 text-ink-800 hover:bg-ink-50 disabled:opacity-50'
  return (
    <button {...props} className={`h-10 rounded-md px-4 font-medium ${styles}`}>
      {children}
    </button>
  )
}

export function Notice({ kind = 'error', children }) {
  const styles =
    kind === 'error'
      ? 'bg-red-50 text-red-700 border-red-200'
      : 'bg-brand-50 text-green-800 border-brand-100'
  return <p className={`rounded-md border px-3 py-2 text-sm ${styles}`}>{children}</p>
}

export function Page({ title, children }) {
  return (
    <main className="mx-auto max-w-md px-4 py-12">
      <p className="text-sm font-medium text-brand-600">TontineCredit</p>
      <h1 className="mt-1 text-2xl font-semibold text-ink-900">{title}</h1>
      <div className="mt-6 space-y-4">{children}</div>
    </main>
  )
}