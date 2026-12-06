const BASE = 'rounded-md border p-3 text-base'

// `ref` and the rest props (tabIndex, id, aria-*) reach the root div, so a page can move focus to a message.
export default function Alert({ variant = 'danger', className = '', children, ref, ...rest }) {
  if (variant === 'info') {
    return (
      <div
        role="status"
        ref={ref}
        {...rest}
        className={`${BASE} border-[#075985] bg-[#E0F2FE] text-[#075985] ${className}`}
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
        className={`${BASE} border-[#166534] bg-[#DCFCE7] text-[#166534] ${className}`}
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
      className={`${BASE} border-danger bg-danger-bg text-danger-ink ${className}`}
    >
      {children}
    </div>
  )
}
