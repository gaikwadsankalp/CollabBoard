// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { AxiosError, AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'

afterEach(() => vi.resetModules())

test('parallel 401 responses share one rotation and retry each request once', async () => {
  const { api, signIn, getSession } = await import('../../src/api/auth')
  let rotations = 0
  let retries = 0
  let originalRequests = 0
  let release!: () => void
  const gate = new Promise<void>(resolve => { release = resolve })
  const user = { id: 'user', name: 'Tester', email: 'tester@example.test' }
  api.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
    const response: AxiosResponse = { data: {}, headers: new AxiosHeaders(), status: 200, statusText: 'OK', config }
    if (config.url === '/auth/login') return { ...response, data: { accessToken: 'first', user } }
    if (config.url === '/auth/refresh') {
      rotations++
      await gate
      return { ...response, data: { accessToken: 'second', user } }
    }
    if (config.headers.get('Authorization') === 'Bearer second') {
      retries++
      return { ...response, data: user }
    }
    originalRequests++
    throw new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, { ...response, status: 401 })
  }
  await signIn('login', user.email, 'password')
  const batch = Promise.all([api.get('/me'), api.get('/me')])
  await vi.waitFor(() => expect(originalRequests).toBe(2))
  release()
  await batch
  expect(rotations).toBe(1)
  expect(retries).toBe(2)
  expect(getSession()?.accessToken).toBe('second')
})

test('a rejected refresh clears memory without retrying the refresh endpoint', async () => {
  const { api, signIn, refresh, getSession } = await import('../../src/api/auth')
  let attempts = 0
  api.defaults.adapter = async config => {
    const response = { config, status: 200, statusText: 'OK', headers: {}, data: { accessToken: 'first', user: {} } }
    if (config.url === '/auth/login') return response
    attempts++
    throw new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, { ...response, status: 401 })
  }
  await signIn('login', 'test@example.test', 'password')
  await expect(refresh()).rejects.toThrow()
  expect(getSession()).toBeNull()
  expect(attempts).toBe(1)
  expect(localStorage.length + sessionStorage.length).toBe(0)
})


test('a rate-limited refresh preserves the current session and does not retry automatically', async () => {
  const { api, signIn, refresh, getSession } = await import('../../src/api/auth')
  const user = { id: 'user', name: 'Tester', email: 'tester@example.test' }
  let attempts = 0
  api.defaults.adapter = async config => {
    const response: AxiosResponse = {
      config, status: 200, statusText: 'OK', headers: new AxiosHeaders(),
      data: { accessToken: 'first', user },
    }
    if (config.url === '/auth/login') return response
    attempts++
    throw new AxiosError('Rate limited', 'ERR_BAD_REQUEST', config, undefined, {
      ...response, status: 429, headers: new AxiosHeaders({ 'retry-after': '60' }),
    })
  }
  await signIn('login', user.email, 'password')
  await expect(refresh()).rejects.toMatchObject({ response: { status: 429 } })
  expect(getSession()?.accessToken).toBe('first')
  expect(attempts).toBe(1)
})
