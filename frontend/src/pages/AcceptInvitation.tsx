import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { organizationError, organizations } from '../api/organizations'
import type { Account } from '../types/auth'
import { signOut } from '../api/auth'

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
  return <main className="public-card grid gap-5">
    <h1 className="text-3xl font-semibold">Organization invitation</h1>
    {!/^[\w-]{43}$/.test(token) ? <p role="alert">Invalid invitation link.</p> : user ? <>
      <p>Accept as {user.email}</p><button disabled={busy} onClick={accept}>Join organization</button>
      <button className="secondary" disabled={busy} onClick={async () => {
        setBusy(true)
        try { await signOut() } catch { setError('Sign out failed. Please try again.') } finally { setBusy(false) }
      }}>Switch account</button>
    </> : <><p>Sign in or register with the email address on your invitation.</p>
      <Link to="/login" state={back}>Sign in</Link><Link to="/register" state={back}>Create an account</Link></>}
    {error && <p role="alert">{error}</p>}
  </main>
}
