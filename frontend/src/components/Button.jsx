import Spinner from './Spinner.jsx'

const VARIANTS = {
  primary: 'bg-accent text-on-accent border border-transparent enabled:hover:bg-accent-hover',
  outline: 'bg-secondary text-ink border border-transparent enabled:hover:bg-secondary-hover enabled:hover:text-ink-strong',
}

export default function Button({
  variant = 'primary',
  type = 'button',
  loading = false,
  disabled = false,
  className = '',
  children,
  ...rest
}) {
  return (
    <button
      type={type}
      disabled={disabled || loading}
      aria-busy={loading ? 'true' : undefined}
      className={`inline-flex min-h-11 items-center justify-center gap-2 rounded-md px-4 text-sm font-semibold uppercase tracking-wider disabled:cursor-not-allowed disabled:opacity-50 ${VARIANTS[variant] ?? VARIANTS.primary} ${className}`}
      {...rest}
    >
      {loading ? <Spinner /> : null}
      {children}
    </button>
  )
}
