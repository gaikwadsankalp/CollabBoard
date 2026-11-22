import { statuses, type Board, type Task } from '../types/project'

export interface TaskEvent {
  eventId: string; type: 'TASK_CREATED' | 'TASK_UPDATED' | 'TASK_MOVED' | 'TASK_DELETED' | 'COMMENT_ADDED'
  projectId: string; taskId: string; actorId: string; actorName: string; version: number; task: Task | null; occurredAt: string
}

export function applyBoardEvent(board: Board, event: TaskEvent): Board {
  if (event.type === 'COMMENT_ADDED') return board
  const old = statuses.flatMap(status => board[status].content).find(t => t.id === event.taskId)
  if (old && old.version >= event.version) return board
  // Hidden cards in capped columns require the subsequent authoritative board fetch for totals and overflow.
  if (!old && event.type !== 'TASK_CREATED') return board
  const next = { ...board }
  for (const status of statuses) {
    const add = event.task?.status === status, remove = old?.status === status
    if (!add && !remove) continue
    const page = board[status]
    const content = page.content.filter(t => t.id !== event.taskId)
    if (add && event.task) content.push(event.task)
    content.sort((a,b) => a.position - b.position || a.id.localeCompare(b.id))
    const totalElements = page.totalElements + Number(add) - Number(remove)
    next[status] = { ...page, content: content.slice(0,page.size), totalElements, totalPages: Math.ceil(totalElements / page.size) }
  }
  return next
}
