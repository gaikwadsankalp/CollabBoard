import { useEffect, useState, useSyncExternalStore } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { api, getSession, refresh, signOut, subscribe } from './api/auth'
import type { Account } from './types/auth'
import { Workspace } from './pages/Workspace'
import { AcceptInvitation } from './pages/AcceptInvitation'
import { AuthPage } from './pages/AuthPage'

function Home({ name }: { name: string }) {
  const [displayName, setDisplayName] = useState(name)
  const [health, setHealth] = useState('Checking')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    const controller = new AbortController()
    api.get<Account>('/me', { signal: controller.signal })
      .then(({ data }) => setDisplayName(data.name))
      .catch(() => { if (!controller.signal.aborted) setError('Unable to load account details.') })
    fetch('/api/health', { signal: controller.signal }).then(r => r.json()).then(data => {
      setHealth(data.status === 'UP' ? 'Operational' : 'Unavailable')
    }).catch(() => { if (!controller.signal.aborted) setHealth('Unavailable') })
    return () => controller.abort()
  }, [])
  async function logout() {
    setBusy(true)
    try { await signOut() } catch { setError('Sign out failed. Please try again.') }
    finally { setBusy(false) }
  }
  return <section className="mt-8">

    <p>Signed in as <strong>{displayName}</strong></p>
    <section className="my-6 flex justify-between rounded-xl border border-stone-200 bg-white p-6">
      <h2>Service health</h2><span role="status">{health}</span>
    </section>
    <button disabled={busy} onClick={logout}>Sign out</button>
    {error && <p role="alert">{error}</p>}
  </section>
}

export function App() {
  const session = useSyncExternalStore(subscribe, getSession)
  const [loading, setLoading] = useState(true)
  useEffect(() => {
    let mounted = true
    void refresh().catch(() => undefined).finally(() => { if (mounted) setLoading(false) })
    return () => { mounted = false }
  }, [])
  if (loading) return <main className="p-10" role="status">Restoring session…</main>
  const workspace = (settings: boolean) => session ?
    <Workspace key={session.user.id} userId={session.user.id} settings={settings}><Home name={session.user.name} /></Workspace> :
    <Navigate to="/login" replace />
  return <Routes>
    <Route path="/login" element={<AuthPage key="login" register={false} signedIn={!!session} />} />
    <Route path="/register" element={<AuthPage key="register" register signedIn={!!session} />} />
    <Route path="/invite/accept" element={<AcceptInvitation user={session?.user} />} />
    <Route path="/" element={workspace(false)} />
    <Route path="/orgs/:orgId" element={workspace(false)} />
    <Route path="/orgs/:orgId/projects" element={workspace(false)} />
    <Route path="/orgs/:orgId/projects/:projectId" element={workspace(false)} />
    <Route path="/orgs/:orgId/settings" element={workspace(true)} />
    <Route path="*" element={<main className="p-10"><h1>Page not found</h1></main>} />
  </Routes>
}
