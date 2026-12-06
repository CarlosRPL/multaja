import { useEffect, useState } from 'react'
import OwnerNotificationCard from '../components/OwnerNotificationCard.jsx'
import { minhasNotificacoes } from '../lib/api.js'

export default function OwnerHome() {
  const [notificacoes, setNotificacoes] = useState([])

  useEffect(() => {
    const controller = new AbortController()
    minhasNotificacoes(controller.signal)
      .then((data) => setNotificacoes(Array.isArray(data) ? data : []))
      .catch(() => {})
    return () => controller.abort()
  }, [])

  return (
    <>
      <h1 className="text-xl leading-[1.2] font-semibold">Minhas notificações</h1>
      <div className="mt-4 flex flex-col gap-4">
        {notificacoes.map((n) => (
          <OwnerNotificationCard key={n.id} notificacao={n} />
        ))}
      </div>
    </>
  )
}
