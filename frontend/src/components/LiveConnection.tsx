import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import { Client, ReconnectionTimeMode } from '@stomp/stompjs'
import SockJS from 'sockjs-client'
import { useQueryClient } from '@tanstack/react-query'
import { getSession, refresh } from '../api/auth'
import { applyBoardEvent, type TaskEvent } from '../api/realtime'
import { columnNames, statuses, type Board } from '../types/project'

const Connection = createContext<Client | null>(null)

export function LiveConnection({ userId, children }: { userId: string; children: ReactNode }) {
  const cache = useQueryClient()
  const [connected, setConnected] = useState<Client | null>(null)
  useEffect(() => {
    let active = true, lastToken = ''
    const client = new Client({
      webSocketFactory: () => new SockJS('/ws'),
      reconnectDelay: 1000, maxReconnectDelay: 30000, reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
      connectionTimeout: 10000,
      beforeConnect: async () => {
        let delay = 1000
        while (active && getSession()?.user.id === userId) {
          try {
            const current = getSession()!
            const session = current.accessToken === lastToken ? await refresh() : current
            if (!active || getSession()?.user.id !== userId) return
            lastToken = session.accessToken
            client.connectHeaders = { Authorization: 'Bearer ' + lastToken }
            return
          } catch {
            if (!active || !getSession()) return
            await new Promise(resolve => setTimeout(resolve, delay))
            delay = Math.min(delay * 2, 30000)
          }
        }
      },
      onConnect: () => {
        if (!active) return
        setConnected(client)
        for (const key of ['organizations','organization','project','members']) void cache.invalidateQueries({ queryKey: [key] })
      },
      onWebSocketClose: () => {
        if (!active) return
        setConnected(null)
        for (const key of ['organizations','organization','project']) void cache.invalidateQueries({ queryKey: [key] })
      },
    })
    client.activate()
    return () => { active = false; void client.deactivate() }
  }, [userId, cache])
  return <Connection.Provider value={connected}>{children}</Connection.Provider>
}

export function ConnectionStatus() {
  const connected = useContext(Connection)
  return <span className={'connection ' + (connected ? 'online' : '')} role="status">
    {connected ? 'Live connection online' : 'Live connection offline'}</span>
}

export function useProjectEvents(org: string, project: string, user: string) {
  const client = useContext(Connection)
  const cache = useQueryClient()
  const [notices, setNotices] = useState<string[]>([])
  const [unseen, setUnseen] = useState(0)
  const [highlight, setHighlight] = useState('')
  const [ready, setReady] = useState(false)
  useEffect(() => {
    setReady(false)
    setNotices([]); setUnseen(0); setHighlight('')
    if (!client?.connected) return
    let active = true
    let timer: ReturnType<typeof setTimeout> | undefined
    const ids = new Set<string>(), versions = new Map<string, number>()
    function reloadRelated() {
      for (const key of [['board', project], ['tasks', project], ['activity', project], ['dashboard', org]])
        void cache.invalidateQueries({ queryKey: key })
    }
    const receipt = crypto.randomUUID()
    client.watchForReceipt(receipt, () => {
      if (!active) return
      setReady(true); reloadRelated()
      for (const key of ['history','comments']) void cache.invalidateQueries({ queryKey: [key] })
    })
    const subscription = client.subscribe('/topic/projects/' + project, message => {
      if (!active) return
      const event: TaskEvent = JSON.parse(message.body)
      if (event.projectId !== project || (event.task && event.task.organizationId !== org) || ids.has(event.eventId)) return
      ids.add(event.eventId)
      if (ids.size > 1000) ids.delete(ids.values().next().value!)
      const board = cache.getQueryData<Board>(['board',project])
      const old = board && statuses.flatMap(s => board[s].content).find(t => t.id === event.taskId)
      if (event.type === 'COMMENT_ADDED') {
        void cache.invalidateQueries({ queryKey: ['comments',event.taskId] })
      } else {
        if (event.version <= Math.max(versions.get(event.taskId) ?? -1, old?.version ?? -1)) return
        versions.set(event.taskId,event.version)
        void cache.cancelQueries({ queryKey: ['board',project] })
        cache.setQueryData<Board>(['board',project], current => current && applyBoardEvent(current,event))
      }
      void cache.invalidateQueries({ queryKey: ['history',event.taskId] })
      reloadRelated()
      if (event.actorId !== user) {
        const verbs = { TASK_CREATED: 'created', TASK_UPDATED: 'updated', TASK_MOVED: 'moved', TASK_DELETED: 'deleted', COMMENT_ADDED: 'commented on' }
        const suffix = event.type === 'TASK_MOVED' && event.task ? ' to ' + columnNames[event.task.status] : ''
        const text = event.actorName + ' ' + verbs[event.type] + ' ' + (event.task?.title ?? old?.title ?? 'a task') + suffix
        setNotices(previous => [text, ...previous].slice(0,20)); setUnseen(n => n+1)
        setHighlight(event.taskId)
        clearTimeout(timer); timer = setTimeout(() => setHighlight(''), 2000)
      }
    }, { receipt })
    return () => { active = false; clearTimeout(timer); if (client.connected) subscription.unsubscribe() }
  }, [client, org, project, user, cache])
  return { notices, unseen, highlight, ready, markRead: () => setUnseen(0) }
}
