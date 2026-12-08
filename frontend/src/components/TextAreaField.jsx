export default function TextAreaField({
  id,
  label,
  error,
  ref,
  className = '',
  counter,
  helper,
  maxLength = 1000,
  ...rest
}) {
  const errorId = `${id}-error`
  const helperId = `${id}-helper`
  const describedBy = [helper ? helperId : null, error ? errorId : null].filter(Boolean).join(' ')
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1 block text-sm font-semibold">
        {label}
      </label>
      <textarea
        id={id}
        ref={ref}
        maxLength={maxLength}
        aria-invalid={error ? 'true' : undefined}
        aria-describedby={describedBy || undefined}
        className={`min-h-[120px] w-full resize-y rounded-md border bg-inset px-3 py-2 text-base text-ink placeholder:text-placeholder disabled:cursor-not-allowed disabled:opacity-60 ${
          error ? 'border-danger' : 'border-line-strong focus:border-link'
        }`}
        {...rest}
      />
      {counter !== undefined ? (
        <p
          className={`mt-1 text-right text-sm font-semibold ${
            counter >= maxLength ? 'text-danger-ink' : 'text-ink-muted'
          }`}
        >
          {counter}/{maxLength}
        </p>
      ) : null}
      {helper ? (
        <p id={helperId} className="mt-1 text-sm font-semibold text-ink-muted">
          {helper}
        </p>
      ) : null}
      {error ? (
        <p id={errorId} className="mt-1 text-sm font-semibold text-danger-ink">
          {error}
        </p>
      ) : null}
    </div>
  )
}
