export default function EmptyState({ title, body }) {
  return (
    <div className="rounded-lg border border-line bg-panel px-4 py-12 text-center sm:px-6">
      <h2 className="text-xl font-semibold">{title}</h2>
      <p className="mt-2 text-ink-muted">{body}</p>
    </div>
  )
}
