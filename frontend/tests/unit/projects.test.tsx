// @vitest-environment jsdom
import { afterEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { ProjectList } from '../../src/pages/ProjectList'
import { ProjectBoard } from '../../src/pages/ProjectBoard'
import { projects } from '../../src/api/projects'
import { organizations } from '../../src/api/organizations'
import { type Task } from '../../src/types/project'
import type { Role } from '../../src/types/organization'

vi.mock('../../src/api/projects', async get => ({
  ...await get<typeof import('../../src/api/projects')>(),
  projects: { list: vi.fn(), get: vi.fn(), board: vi.fn(), tasks: vi.fn() },
}))
vi.mock('../../src/api/organizations', () => ({ organizations: { members: vi.fn() } }))
afterEach(() => { cleanup(); vi.resetAllMocks() })
const org = { id: 'alpha', name: 'Alpha', role: 'MEMBER' as Role }
const project = { id: 'p1', name: 'Design', organizationId: org.id, description: 'Research',
  createdAt: '', updatedAt: '', createdBy: 'u1' }
const empty = { content: [], size: 12, page: 0, totalPages: 0, totalElements: 0 }
function mount(view: React.ReactElement) {
  render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    {view}</QueryClientProvider></MemoryRouter>)
}

test('member sees loading and an empty project list without management controls', async () => {
  vi.mocked(projects.list).mockResolvedValue(empty)
  mount(<ProjectList org={org} />)
  expect(screen.getByRole('status').textContent).toContain('Loading')
  await screen.findByText('No projects on this page.')
  expect(screen.queryByRole('button', { name: 'Create project' })).toBeNull()
})

test('admin can create projects, change pages and sort the list', async () => {
  vi.mocked(projects.list).mockResolvedValue({ ...empty, content: [project], totalPages: 2, totalElements: 13 })
  mount(<ProjectList org={{ ...org, role: 'ADMIN' }} />)
  const link = await screen.findByRole('link', { name: 'Design' })
  expect(link.getAttribute('href')).toBe('/orgs/alpha/projects/p1')
  expect(screen.getByRole('button', { name: 'Create project' })).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Next' }))
  await waitFor(() => expect(projects.list).toHaveBeenCalledWith('alpha', 1, 'createdAt,desc'))
  fireEvent.change(screen.getByLabelText('Sort projects'), { target: { value: 'name,asc' } })
  await waitFor(() => expect(projects.list).toHaveBeenCalledWith('alpha', 0, 'name,asc'))
})

test('failed project list renders an error instead of an empty list', async () => {
  vi.mocked(projects.list).mockRejectedValue(new Error())
  mount(<ProjectList org={org} />)
  await screen.findByRole('alert')
  expect(screen.queryByText('No projects on this page.')).toBeNull()
  vi.mocked(projects.list).mockResolvedValue(empty)
  fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
  await screen.findByText('No projects on this page.')
  expect(screen.queryByRole('alert')).toBeNull()
})

test('an organization/project route mismatch does not render the returned project or fetch its board', async () => {
  vi.mocked(projects.get).mockResolvedValue({ ...project, organizationId: 'other' })
  mount(<ProjectBoard org={org} id="p1" userId="u1" />)
  expect((await screen.findByRole('alert')).textContent).toContain('Resource not found')
  expect(screen.queryByText('Design')).toBeNull()
  expect(projects.board).not.toHaveBeenCalled()
})

test('board renders scoped cards and grants member actions by creator and assignee', async () => {
  vi.mocked(projects.get).mockResolvedValue(project)
  vi.mocked(organizations.members).mockResolvedValue([
    { id: 'm', userId: 'me', name: 'Dana', email: 'dana@example.test', role: 'MEMBER' },
  ])
  const sample: Task = { id: 'own', projectId: project.id, organizationId: org.id, createdBy: 'me',
    title: 'Outline', description: 'Draft agenda', status: 'TODO', priority: 'URGENT', assigneeId: null,
    dueDate: '2020-01-01', position: 0, version: 2 }
  vi.mocked(projects.board).mockResolvedValue({
    TODO: { ...empty, totalElements: 1, content: [sample] },
    IN_PROGRESS: { ...empty, totalElements: 1, content: [{ ...sample, id: 'assigned', title: 'Review', status: 'IN_PROGRESS', createdBy: 'other', assigneeId: 'me' }] },
    IN_REVIEW: empty,
    DONE: { ...empty, totalElements: 1, content: [{ ...sample, id: 'other', title: 'Archive', status: 'DONE', createdBy: 'other' }] },
  })
  mount(<ProjectBoard org={org} id={project.id} userId="me" />)
  await screen.findByRole('heading', { name: 'Tasks (3)' })
  for (const heading of ['To do (1)', 'In progress (1)', 'In review (0)', 'Done (1)'])
    expect(screen.getByRole('heading', { name: heading })).toBeTruthy()
  function card(title: string) { return within(screen.getByText(title, { exact: true }).closest('li')!) }
  const own = card('Outline'), assigned = card('Review'), other = card('Archive')
  expect(own.getByText('Draft agenda')).toBeTruthy()
  expect(own.getByText('URGENT')).toBeTruthy()
  expect(own.getByText(/Overdue.*2020-01-01/)).toBeTruthy()
  expect(assigned.getByText('Dana')).toBeTruthy()
  expect(own.getByRole('button', { name: 'Delete task' })).toBeTruthy()
  expect(assigned.getByRole('button', { name: 'Move Review' })).toBeTruthy()
  expect(assigned.getByRole('button', { name: 'Edit task' })).toBeTruthy()
  expect(assigned.queryByRole('button', { name: 'Delete task' })).toBeNull()
  expect(other.getByRole('button', { name: 'Discussion' })).toBeTruthy()
  for (const name of ['Move Archive', 'Edit task', 'Delete task']) expect(other.queryByRole('button', { name })).toBeNull()
  expect(other.queryByText(/Overdue/)).toBeNull()
})
