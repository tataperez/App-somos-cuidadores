import { useAuth } from '../auth/AuthProvider'

export default function WorkerHomePage() {
  const { user } = useAuth()
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-semibold">Hola, {user?.fullName}</h1>
      <section className="rounded-md border border-ink/10 bg-white p-5">
        <h2 className="text-lg font-medium">Mi agenda</h2>
        <p className="mt-2 text-ink/70">
          Aquí verás tus próximos servicios, con su dirección y horario, en cuanto se habilite la planificación.
        </p>
      </section>
    </div>
  )
}
