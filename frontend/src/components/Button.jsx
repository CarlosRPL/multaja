const VARIANTS = {
  primary: 'bg-accent text-white hover:bg-accent-hover border border-transparent',
  outline: 'bg-panel text-ink border border-line hover:bg-surface',
}

export default function Button({
  variant = 'primary',
  type = 'button',
  className = '',
  children,
  ...rest
}) {
  return (
    <button
      type={type}
      className={`inline-flex min-h-11 items-center justify-center gap-2 rounded-md px-4 text-base font-semibold disabled:cursor-not-allowed disabled:opacity-60 ${VARIANTS[variant] ?? VARIANTS.primary} ${className}`}
      {...rest}
    >
      {children}
    </button>
  )
}
