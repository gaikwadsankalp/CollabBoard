import { lazy, Suspense, useEffect, useState, useSyncExternalStore } from 'react'
import { Link, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { isAxiosError } from 'axios'
import { api, getSession, refresh, subscribe } from './api/auth'
import type { Account } from './types/auth'
import { AcceptInvitation } from './pages/AcceptInvitation'
import { AuthPage } from './pages/AuthPage'

const Workspace = lazy(async () => ({ default: (await import('./pages/Workspace')).Workspace }))

function Home({ name }: { name: string }) {
  const [displayName, setDisplayName] = useState(name)
  const [health, setHealth] = useState('Checking')
  const [error, setError] = useState('')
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
  return (
    <section className="mt-6 pt-5 border-t border-[#E5E5E5] flex items-center justify-between gap-4 flex-wrap text-xs text-[#737373]">
      <p className="m-0">Signed in as <strong className="text-[#171717] font-medium">{displayName}</strong></p>
      <div className="flex items-center gap-2">
        <h2 className="m-0 text-xs font-medium text-[#737373]">Service health</h2>
        <span role="status" className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded border border-[#E5E5E5] bg-white text-[#171717] font-medium">
          <span className={'w-1.5 h-1.5 rounded-full ' + (health === 'Operational' ? 'bg-[#15803D]' : 'bg-[#A3A3A3]')} aria-hidden="true" />
          {health}
        </span>
      </div>
      {error && <p role="alert" className="m-0 w-full">{error}</p>}
    </section>
  )
}

type RestoreFailure = { message: string; retryAt: number }

function restoreFailure(error: unknown): RestoreFailure | null {
  const now = Date.now()
  if (isAxiosError(error)) {
    const status = error.response?.status
    if (status === 401 || status === 403) return null
    if (status === 429) {
      const header = String(error.response?.headers['retry-after'] ?? '').trim()
      const seconds = /^\d+$/.test(header) ? Number(header) : NaN
      const date = header ? Date.parse(header) : NaN
      const delay = Number.isFinite(seconds) ? seconds * 1000
        : Number.isFinite(date) ? Math.max(0, date - now) : 60_000
      return { message: 'Too many session requests. Your workspace has not been changed.', retryAt: now + delay }
    }
  }
  return { message: 'We could not restore your session. Check your connection and try again.', retryAt: now }
}

export function App() {
  const session = useSyncExternalStore(subscribe, getSession)
  const location = useLocation()
  const [loading, setLoading] = useState(true)
  const [failure, setFailure] = useState<RestoreFailure | null>(null)
  const [attempt, setAttempt] = useState(0)
  const [clock, setClock] = useState(() => Date.now())
  useEffect(() => {
    let mounted = true
    void refresh().then(() => {
      if (mounted) setFailure(null)
    }).catch((error: unknown) => {
      if (mounted) {
        setFailure(restoreFailure(error))
        setClock(Date.now())
      }
    }).finally(() => { if (mounted) setLoading(false) })
    return () => { mounted = false }
  }, [attempt])
  useEffect(() => {
    if (!failure || failure.retryAt <= Date.now()) return
    const timer = window.setInterval(() => {
      const now = Date.now()
      setClock(now)
      if (now >= failure.retryAt) window.clearInterval(timer)
    }, 250)
    return () => window.clearInterval(timer)
  }, [failure])
  if (loading) return <main className="p-10 loading" role="status">Restoring session…</main>
  const publicAuth = location.pathname === '/login' || location.pathname === '/register'
  if (!session && failure && !publicAuth) {
    const remaining = Math.max(0, Math.ceil((failure.retryAt - clock) / 1000))
    return (
      <div className="auth-shell">
        <main className="public-card">
          <h1>Restore your session</h1>
          <p role="alert">{failure.message}</p>
          <p className="public-subtitle">{remaining > 0 ? `Try again in ${remaining} seconds.` : 'You can retry now.'}</p>
          <button type="button" disabled={remaining > 0} onClick={() => {
            if (Date.now() < failure.retryAt) return
            setLoading(true)
            setFailure(null)
            setAttempt(current => current + 1)
          }}>Retry session</button>
        </main>
      </div>
    )
  }
  const workspace = (settings: boolean) => session ?
    <Suspense fallback={<main className="loading p-10" role="status">Loading workspace…</main>}><Workspace key={session.user.id} userId={session.user.id} settings={settings}><Home name={session.user.name} /></Workspace></Suspense> :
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
    <Route path="*" element={<div className="auth-shell"><main className="public-card"><h1>Page not found</h1><Link className="auth-footer-link" to="/">Return to workspace</Link></main></div>} />
  </Routes>
}
