const BASE = 'rounded-md border border-l-4 p-3 text-base text-ink'

// `ref` and the rest props (tabIndex, id, aria-*) reach the root div, so a page can move focus to a message.
export default function Alert({ variant = 'danger', className = '', children, ref, ...rest }) {
  if (variant === 'info') {
    return (
      <div
        role="status"
        ref={ref}
        {...rest}
        className={`${BASE} border-link bg-info-bg ${className}`}
      >
        {children}
      </div>
    )
  }
  if (variant === 'success') {
    return (
      <div
        role="status"
        ref={ref}
        {...rest}
        className={`${BASE} border-accent bg-success-bg ${className}`}
      >
        {children}
      </div>
    )
  }
  return (
    <div
      role="alert"
      ref={ref}
      {...rest}
      className={`${BASE} border-danger bg-danger-bg ${className}`}
    >
      {children}
    </div>
  )
}
