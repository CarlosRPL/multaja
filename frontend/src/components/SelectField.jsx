export default function SelectField({ id, label, error, ref, className = '', children, ...rest }) {
  const errorId = `${id}-error`
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1 block text-sm font-semibold">
        {label}
      </label>
      <select
        id={id}
        ref={ref}
        aria-invalid={error ? 'true' : undefined}
        aria-describedby={error ? errorId : undefined}
        className={`min-h-11 w-full rounded-[6px] border bg-panel px-3 text-base disabled:cursor-not-allowed disabled:opacity-60 ${
          error ? 'border-danger' : 'border-line'
        }`}
        {...rest}
      >
        {children}
      </select>
      {error ? (
        <p id={errorId} className="mt-1 text-sm font-semibold text-danger-ink">
          {error}
        </p>
      ) : null}
    </div>
  )
}
