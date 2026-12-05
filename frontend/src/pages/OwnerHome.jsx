import EmptyState from '../components/EmptyState.jsx'

export default function OwnerHome() {
  return (
    <>
      <h1 className="text-xl leading-[1.2] font-semibold">Minhas notificações</h1>
      <div className="mt-4">
        <EmptyState
          title="Nenhuma notificação por enquanto"
          body="Quando uma notificação for registrada para a sua unidade, ela aparecerá aqui."
        />
      </div>
    </>
  )
}
