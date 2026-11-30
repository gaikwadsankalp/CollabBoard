import { ValidatedForm } from '../components/Interface'
import { BrandMark } from '../components/Icons'
import { useState, type FormEvent } from 'react'
import axios from 'axios'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { signIn } from '../api/auth'

export function AuthPage({ register, signedIn }: { register: boolean; signedIn: boolean }) {
  const { state } = useLocation()
  const invite = typeof state?.invite === 'string' && /^[\w-]{43}$/.test(state.invite) ? state.invite : null
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  if (signedIn) return <Navigate to={invite ? '/invite/accept?token=' + invite : '/'} replace />
  const title = register ? 'Create an account' : 'Sign in'
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = new FormData(event.currentTarget)
    const password = String(fields.get('password'))
    if (new TextEncoder().encode(password).length > 72) {
      setError('Use a password of at most 72 UTF-8 bytes.')
      return
    }
    setError('')
    setBusy(true)
    try {
      await signIn(register ? 'register' : 'login', String(fields.get('email')), password,
        register ? String(fields.get('name')) : undefined)
    } catch (failure) {
      const status = axios.isAxiosError(failure) ? failure.response?.status : undefined
      const messages: Record<number, string> = {
        400: 'Check the form and try again.', 401: 'Invalid email or password.',
        409: 'This email is already registered.', 429: 'Too many attempts. Try again in a minute.',
      }
      setError(messages[status ?? 0] ?? 'Unable to connect. Please try again.')
    } finally { setBusy(false) }
  }

  return (
    <div className="auth-shell">
      <main className="public-card">
        <p className="brand"><BrandMark />CollabBoard</p>
        <h1>{title}</h1>
        <p className="public-subtitle">
          {register ? 'Set up your account to collaborate with your team.' : 'Sign in to access your organizations and boards.'}
        </p>
        <ValidatedForm onSubmit={submit}>
          {register && <label>Name<input name="name" autoComplete="name" required maxLength={100} /></label>}
          <label>Email address<input name="email" type="email" autoComplete="email" required maxLength={255} /></label>
          <label>Password<input name="password" type="password" autoComplete={register ? 'new-password' : 'current-password'}
            aria-describedby={register ? 'password-guidance' : undefined} required minLength={register ? 8 : 1} maxLength={72} /></label>
          {register && <p id="password-guidance" className="text-xs text-[#737373] m-0">Use at least 8 characters.</p>}
          {error && <p role="alert" className="alert-banner m-0">{error}</p>}
          <button disabled={busy} className="w-full mt-1">{busy ? 'Please wait…' : title}</button>
        </ValidatedForm>
        <Link state={invite ? { invite } : null} className="auth-footer-link" to={register ? '/login' : '/register'}>
          {register ? 'Sign in to an existing account' : 'Create an account'}
        </Link>
      </main>
    </div>
  )
}
