// @vitest-environment jsdom
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, useLocation } from 'react-router-dom'
import { AxiosError, AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { App } from '../../src/App'
import * as auth from '../../src/api/auth'

vi.mock('../../src/api/auth', () => ({
  refresh: vi.fn(), signIn: vi.fn(), signOut: vi.fn(),
  subscribe: () => () => undefined, getSession: () => null,
}))
function refreshError(status: number, retryAfter?: string) {
  const config: InternalAxiosRequestConfig = { headers: new AxiosHeaders() }
  const response: AxiosResponse = {
    config, status, statusText: String(status), data: {},
    headers: new AxiosHeaders(retryAfter === undefined ? {} : { 'retry-after': retryAfter }),
  }
  return new AxiosError('Session refresh failed', 'ERR_BAD_REQUEST', config, undefined, response)
}

function CurrentPath() {
  return <span data-testid="current-path">{useLocation().pathname}</span>
}

beforeEach(() => { vi.mocked(auth.refresh).mockReset().mockRejectedValue(refreshError(401)) })
afterEach(() => { cleanup(); vi.clearAllMocks() })

test('boot restores the session and redirects a signed-out protected route to login', async () => {
  render(<MemoryRouter initialEntries={['/']}><App /></MemoryRouter>)
  expect(screen.getByRole('status').textContent).toMatch(/Restoring/)
  await screen.findByRole('heading', { name: 'Sign in' })
  expect(auth.refresh).toHaveBeenCalledTimes(1)
  const email = screen.getByLabelText('Email address') as HTMLInputElement
  fireEvent.change(email, { target: { value: 'invalid' } })
  expect(email.validity.typeMismatch).toBe(true)
  fireEvent.change(email, { target: { value: 'tester@example.test' } })
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'valid-password' } })
  fireEvent.click(screen.getByRole('button', { name: 'Sign in' }))
  await waitFor(() => expect(auth.signIn).toHaveBeenCalledWith('login', 'tester@example.test', 'valid-password', undefined))
})

test('registration validates required fields and the BCrypt byte limit', async () => {
  render(<MemoryRouter initialEntries={['/register']}><App /></MemoryRouter>)
  await screen.findByRole('heading', { name: 'Create an account' })
  const name = screen.getByLabelText('Name') as HTMLInputElement
  expect(name.validity.valueMissing).toBe(true)
  fireEvent.change(name, { target: { value: 'Tester' } })
  fireEvent.change(screen.getByLabelText('Email address'), { target: { value: 'tester@example.test' } })
  const password = screen.getByLabelText('Password') as HTMLInputElement
  expect(password.minLength).toBe(8)
  fireEvent.change(password, { target: { value: 'é'.repeat(37) } })
  fireEvent.click(screen.getByRole('button', { name: 'Create an account' }))
  expect((await screen.findByRole('alert')).textContent).toContain('72 UTF-8 bytes')
  expect(auth.signIn).not.toHaveBeenCalled()
  fireEvent.change(password, { target: { value: 'valid-password' } })
  fireEvent.click(screen.getByRole('button', { name: 'Create an account' }))
  await waitFor(() => expect(auth.signIn).toHaveBeenCalledWith('register', 'tester@example.test', 'valid-password', 'Tester'))
})


test('a rate-limited session restoration preserves the protected URL and respects Retry-After', async () => {
  vi.mocked(auth.refresh).mockRejectedValueOnce(refreshError(429, '60'))
  const path = '/orgs/example/projects/project'
  render(<MemoryRouter initialEntries={[path]}><App /><CurrentPath /></MemoryRouter>)
  await screen.findByRole('heading', { name: 'Restore your session' })
  expect(screen.getByRole('alert').textContent).toContain('Too many session requests')
  expect(screen.getByTestId('current-path').textContent).toBe(path)
  expect(screen.queryByRole('heading', { name: 'Sign in' })).toBeNull()
  const retry = screen.getByRole('button', { name: 'Retry session' }) as HTMLButtonElement
  expect(retry.disabled).toBe(true)
  fireEvent.click(retry)
  expect(auth.refresh).toHaveBeenCalledTimes(1)
})

test('a temporary refresh failure permits retry and only redirects after an authentication rejection', async () => {
  vi.mocked(auth.refresh).mockRejectedValueOnce(new AxiosError('Network unavailable', 'ERR_NETWORK'))
  const path = '/orgs/example'
  render(<MemoryRouter initialEntries={[path]}><App /><CurrentPath /></MemoryRouter>)
  await screen.findByRole('heading', { name: 'Restore your session' })
  expect(screen.getByTestId('current-path').textContent).toBe(path)
  expect(screen.getByRole('alert').textContent).toContain('could not restore your session')
  const retry = screen.getByRole('button', { name: 'Retry session' }) as HTMLButtonElement
  expect(retry.disabled).toBe(false)
  fireEvent.click(retry)
  await screen.findByRole('heading', { name: 'Sign in' })
  expect(auth.refresh).toHaveBeenCalledTimes(2)
  expect(screen.getByTestId('current-path').textContent).toBe('/login')
})
