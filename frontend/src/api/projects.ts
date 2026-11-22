import axios from 'axios'
import { api } from './auth'
import type { Project, Page, Task, TaskInput, Status, Board, Filters } from '../types/project'

const projectPath = (id: string) => '/projects/' + encodeURIComponent(id)
const orgProjects = (id: string) => '/organizations/' + encodeURIComponent(id) + '/projects'
type ProjectInput = Pick<Project, 'name' | 'description'>
export const projects = {
  list: async (org: string, page: number, sort: string) =>
    (await api.get<Page<Project>>(orgProjects(org), { params: { page, size: 12, sort } })).data,
  create: async (org: string, input: ProjectInput) => (await api.post<Project>(orgProjects(org), input)).data,
  get: async (id: string) => (await api.get<Project>(projectPath(id))).data,
  update: async (id: string, input: ProjectInput) => (await api.patch<Project>(projectPath(id), input)).data,
  delete: (id: string) => api.delete(projectPath(id)),
  board: async (id: string) => (await api.get<Board>(projectPath(id) + '/board')).data,
  tasks: async (id: string, page: number, filters: Filters) => {
    const params = { ...Object.fromEntries(Object.entries(filters).filter(([, v]) => v !== '')), page, size: 20 }
    return (await api.get<Page<Task>>(projectPath(id) + '/tasks', { params })).data
  },
  newTask: async (id: string, input: TaskInput) => (await api.post<Task>(projectPath(id) + '/tasks', input)).data,
  task: async (id: string) => (await api.get<Task>('/tasks/' + id)).data,
  moveTask: async (id: string, status: Status, position: number, version: number) =>
    (await api.post<Task>('/tasks/' + id + '/move', { status, position, version })).data,
  editTask: async (id: string, input: Partial<TaskInput> & { version: number }) => (await api.patch<Task>('/tasks/' + id, input)).data,
  deleteTask: (id: string) => api.delete('/tasks/' + id),
}
export function conflictingTask(error: unknown): Task | undefined {
  if (axios.isAxiosError(error) && error.response?.status === 409 && error.response.data?.code === 'STALE_VERSION')
    return error.response.data.currentTask
}
export function projectError(error: unknown) {
  if (!axios.isAxiosError(error)) return 'Unable to complete the request. Please try again.'
  switch (error.response?.data?.code) {
    case 'PROJECT_NAME_EXISTS': return 'A project with this name already exists in this organization.'
    case 'NOT_FOUND': return 'Resource not found.'
    case 'FORBIDDEN': return 'You do not have permission for this action.'
    case 'VALIDATION': return 'Check the supplied fields and try again.'
    default: return 'Unable to complete the request. Please try again.'
  }
}
