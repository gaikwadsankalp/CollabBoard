// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { TaskDiscussion } from '../../src/components/TaskDiscussion'
import { collaboration } from '../../src/api/collaboration'
import type { Task } from '../../src/types/project'

afterEach(() => { cleanup(); vi.restoreAllMocks() })
const task: Task = { id: 't', projectId: 'p', organizationId: 'o', title: 'Design', createdBy: 'owner',
  assigneeId: null, status: 'TODO', priority: 'LOW', position: 1, version: 0, description: null, dueDate: null }
function mount(manager: boolean) {
  const fixture = { id: 'c', taskId: 't', authorId: 'other', authorName: 'Alex', content: 'Review this',
    createdAt: '2026-11-22T12:00:00Z' }
  vi.spyOn(collaboration, 'comments').mockResolvedValue([fixture])
  vi.spyOn(collaboration, 'history').mockResolvedValue([])
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <TaskDiscussion task={task} user="user" manager={manager} /></QueryClientProvider>)
}
test('member can discuss another author’s task and retains a rejected draft', async () => {
  mount(false)
  await screen.findByText('Review this')
  expect(screen.queryByText('Delete comment')).toBeNull()
  vi.spyOn(collaboration, 'add').mockRejectedValue(new Error())
  fireEvent.change(screen.getByLabelText('New comment'), { target: { value: 'My draft' } })
  fireEvent.click(screen.getByText('Post comment'))
  await screen.findByRole('alert')
  expect(screen.getByDisplayValue('My draft')).toBeTruthy()
})
test('manager can moderate another author’s comment', async () => {
  mount(true)
  expect(await screen.findByRole('button', { name: 'Delete comment' })).toBeTruthy()
  expect(await screen.findByText('No activity yet.')).toBeTruthy()
})
