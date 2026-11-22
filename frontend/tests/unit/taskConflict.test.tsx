// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { projects } from '../../src/api/projects'
import { TaskForm } from '../../src/components/TaskForm'
import type { Task } from '../../src/types/project'

// jsdom does not implement the browser's native modal opening operation.
HTMLDialogElement.prototype.showModal = function () { this.open = true }
afterEach(() => { cleanup(); vi.restoreAllMocks() })
const original: Task = { id: 'task', projectId: 'project', organizationId: 'org', title: 'Original', description: null,
  createdBy: 'creator', assigneeId: null, priority: 'LOW', status: 'TODO', dueDate: null, version: 4, position: 1 }
const server: Task = { ...original, title: 'Another edit', status: 'DONE', version: 5 }
function stale(task: Task) {
  return { isAxiosError: true, response: { status: 409, data: { code: 'STALE_VERSION', currentTask: task } } }
}
async function edit() {
  const save = vi.spyOn(projects, 'editTask').mockRejectedValueOnce(stale(server))
  const saved = vi.fn()
  render(<TaskForm task={original} project="project" members={[]} status="TODO" saved={saved} close={() => {}} />)
  fireEvent.change(screen.getByLabelText('Title'), { target: { value: 'My edit' } })
  fireEvent.click(screen.getByText('Save task'))
  await screen.findByText('Another edit')
  expect(screen.getByText('My edit')).toBeTruthy()
  expect(save).toHaveBeenCalledWith('task', { title: 'My edit', version: 4 })
  expect(saved).not.toHaveBeenCalled()
  return { save, saved }
}
test('keep mine retries only edited fields and prompts again on another conflict', async () => {
  const { save, saved } = await edit()
  save.mockRejectedValueOnce(stale({ ...server, title: 'Third edit', version: 6 }))
    .mockResolvedValueOnce({ ...server, title: 'My edit', version: 7 })
  fireEvent.click(screen.getByText('Keep mine'))
  await screen.findByText('Third edit')
  expect(save).toHaveBeenNthCalledWith(2, 'task', { title: 'My edit', version: 5 })
  fireEvent.click(screen.getByText('Keep mine'))
  await waitFor(() => expect(saved).toHaveBeenCalledTimes(1))
  expect(save).toHaveBeenNthCalledWith(3, 'task', { title: 'My edit', version: 6 })
})
test('use theirs fetches latest task into the editor without writing the draft', async () => {
  const { save } = await edit()
  vi.spyOn(projects, 'task').mockResolvedValueOnce({ ...server, title: 'Latest title', version: 6 })
  fireEvent.click(screen.getByText('Use theirs'))
  await screen.findByDisplayValue('Latest title')
  expect(projects.task).toHaveBeenCalledWith('task')
  expect(save).toHaveBeenCalledTimes(1)
})
