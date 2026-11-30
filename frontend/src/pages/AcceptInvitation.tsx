import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { organizationError, organizations } from '../api/organizations'
import type { Account } from '../types/auth'
import { signOut } from '../api/auth'
import { BrandMark } from '../components/Icons'

export function AcceptInvitation({ user }: { user?: Account }) {
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function accept() {
    setBusy(true)
    try { const org = await organizations.accept(token); navigate('/orgs/' + org.id, { replace: true }) }
    catch (err) { setError(organizationError(err)) }
    finally { setBusy(false) }
  }
  const back = { invite: token }
  return (
    <div className="auth-shell">
      <main className="public-card grid gap-4">
        <p className="brand mb-1"><BrandMark />CollabBoard</p>
        <h1>Organization invitation</h1>
        {!/^[\w-]{43}$/.test(token) ? (
          <p role="alert" className="alert-banner m-0">Invalid invitation link.</p>
        ) : user ? (
          <>
            <p className="public-subtitle mb-0">Accept as <strong>{user.email}</strong></p>
            <div className="grid gap-2">
              <button disabled={busy} onClick={accept}>Join organization</button>
              <button className="secondary" disabled={busy} onClick={async () => {
                setBusy(true)
                try { await signOut() } catch { setError('Sign out failed. Please try again.') } finally { setBusy(false) }
              }}>Switch account</button>
            </div>
          </>
        ) : (
          <>
            <p className="public-subtitle mb-0">Sign in or register with the email address on your invitation.</p>
            <div className="flex gap-4">
              <Link className="auth-footer-link mt-0" to="/login" state={back}>Sign in</Link>
              <Link className="auth-footer-link mt-0" to="/register" state={back}>Create an account</Link>
            </div>
          </>
        )}
        {error && <p role="alert" className="alert-banner m-0">{error}</p>}
      </main>
    </div>
  )
}
