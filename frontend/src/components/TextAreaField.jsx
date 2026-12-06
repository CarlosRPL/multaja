export default function TextAreaField({ id, label, error, ref, className = '', counter, ...rest }) {
  const errorId = `${id}-error`
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1 block text-sm font-semibold">
        {label}
      </label>
      <textarea
        id={id}
        ref={ref}
        aria-invalid={error ? 'true' : undefined}
        aria-describedby={error ? errorId : undefined}
        className={`min-h-[120px] w-full resize-y rounded-[6px] border bg-panel px-3 py-2 text-base disabled:cursor-not-allowed disabled:opacity-60 ${
          error ? 'border-danger' : 'border-line'
        }`}
        {...rest}
      />
      {counter !== undefined ? (
        <p
          className={`mt-1 text-right text-sm font-semibold ${
            counter >= 1000 ? 'text-danger-ink' : 'text-ink-muted'
          }`}
        >
          {counter}/1000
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
