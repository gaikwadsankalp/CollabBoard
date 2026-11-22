import { test, expect } from 'vitest'
import { applyBoardEvent, type TaskEvent } from '../../src/api/realtime'
import type { Board, Task } from '../../src/types/project'

const task: Task = { id: 't', projectId: 'p', organizationId: 'o', title: 'Design', createdBy: 'u',
  assigneeId: null, status: 'TODO', priority: 'LOW', position: 1, version: 2, description: null, dueDate: null }
const empty = { content: [], totalPages: 0, size: 50, page: 0, totalElements: 0 }
const board: Board = { TODO: { ...empty, content: [task], totalPages: 1, totalElements: 1 },
  IN_PROGRESS: empty, IN_REVIEW: empty, DONE: empty }
const event: TaskEvent = { eventId: 'e', type: 'TASK_MOVED', projectId: 'p', taskId: 't', actorId: 'u',
  actorName: 'Tester', occurredAt: '', version: 3, task: { ...task, version: 3, status: 'DONE' } }
test('a newer move changes both column counts and the task snapshot once', () => {
  const next = applyBoardEvent(board, event)
  expect(next.TODO.totalElements).toBe(0)
  expect(next.DONE.content).toEqual([event.task])
  expect(next.DONE.totalElements).toBe(1)
  expect(applyBoardEvent(next,event)).toBe(next)
  expect(applyBoardEvent(next,{ ...event, version: 2 })).toBe(next)
  expect(board.TODO.content).toEqual([task])
})
test('a deletion tombstone removes the task and comments preserve the task version', () => {
  expect(applyBoardEvent(board,{ ...event, type: 'COMMENT_ADDED' })).toBe(board)
  expect(applyBoardEvent(board,{ ...event, type: 'TASK_DELETED', task: null }).TODO.content).toEqual([])
})
