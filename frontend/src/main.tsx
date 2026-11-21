import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'

type Health = 'Checking' | 'Operational' | 'Unavailable'

function App() {
  const [health, setHealth] = useState<Health>('Checking')

  useEffect(() => {
    const controller = new AbortController()
    async function checkHealth() {
      try {
        const response = await fetch('/api/health', { signal: controller.signal })
        const body = await response.json()
        setHealth(response.ok && body.status === 'UP' ? 'Operational' : 'Unavailable')
      } catch {
        if (!controller.signal.aborted) setHealth('Unavailable')
      }
    }
    void checkHealth()
    return () => controller.abort()
  }, [])

  return (
    <main className="mx-auto max-w-2xl px-6 py-20 sm:py-32">
      <h1 className="text-4xl font-semibold tracking-tight">CollabBoard</h1>
      <section className="mt-8 flex items-center justify-between rounded-xl border border-stone-200 bg-white p-6">
        <h2 className="font-medium">Service health</h2>
        <span role="status" className={health === 'Operational' ? 'text-emerald-800' : 'text-stone-700'}>
          {health}
        </span>
      </section>
    </main>
  )
}

createRoot(document.getElementById('root')!).render(<App />)
