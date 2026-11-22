import axios, { type InternalAxiosRequestConfig } from 'axios'
import type { Session } from '../types/auth'

export const api = axios.create({
  baseURL: '/api', withCredentials: true,
  xsrfCookieName: 'XSRF-TOKEN', xsrfHeaderName: 'X-XSRF-TOKEN',
})

let session: Session | null = null
let generation = 0
let pending: Promise<Session> | null = null
const listeners = new Set<() => void>()
export const getSession = () => session
export function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}

function publish(value: Session | null) {
  session = value
  for (const listener of listeners) listener()
}

export function refresh(): Promise<Session> {
  if (pending) return pending
  const started = generation
  pending = api.post<Session>('/auth/refresh').then(({ data }) => {
    if (started === generation) publish(data)
    return data
  }).catch((error: unknown) => {
    if (started === generation && axios.isAxiosError(error) && [401, 403].includes(error.response?.status ?? 0)) publish(null)
    throw error
  }).finally(() => { pending = null })
  return pending
}

export async function signIn(mode: 'login' | 'register', email: string, password: string, name?: string) {
  const { data } = await api.post<Session>('/auth/' + mode, { name, email, password })
  generation++
  publish(data)
}

export async function signOut() {
  if (pending) await pending.catch(() => undefined)
  try {
    await api.post('/auth/logout')
  } catch (error) {
    if (!axios.isAxiosError(error) || error.response?.status !== 401) throw error
  }
  generation++
  publish(null)
}

type Retriable = InternalAxiosRequestConfig & { retried?: boolean; generation?: number }
api.interceptors.request.use((config: Retriable) => {
  if (!config.url?.startsWith('/auth/') && session) {
    config.headers.set('Authorization', 'Bearer ' + session.accessToken)
    config.generation = generation
  }
  return config
})
api.interceptors.response.use(response => response, async (error: unknown) => {
  if (!axios.isAxiosError(error)) throw error
  const config: Retriable | undefined = error.config
  if (error.response?.status !== 401 || !config || config.retried || config.url?.startsWith('/auth/')
      || !session || config.generation !== generation) throw error
  config.retried = true
  // A delayed 401 can arrive after another request already refreshed this token.
  if (config.headers.get('Authorization') === 'Bearer ' + session.accessToken) await refresh()
  if (!session || config.generation !== generation) throw error
  return api.request(config)
})
