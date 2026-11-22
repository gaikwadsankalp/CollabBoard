export interface Project {
  id: string; organizationId: string; name: string; description: string | null
  createdBy: string; createdAt: string; updatedAt: string
}
export interface Page<T> { content: T[]; page: number; size: number; totalElements: number; totalPages: number }
export const statuses = ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'] as const
export const priorities = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'] as const
export type Status = typeof statuses[number]
export type Priority = typeof priorities[number]
export const columnNames: Record<Status, string> = { TODO: 'To do', IN_PROGRESS: 'In progress', IN_REVIEW: 'In review', DONE: 'Done' }
export interface TaskInput {
  title: string; description: string | null; status: Status; priority: Priority; dueDate: string | null; assigneeId: string | null
}
export interface Task extends TaskInput {
  id: string; organizationId: string; projectId: string; createdBy: string; position: number; version: number
}
export type Board = Record<Status, Page<Task>>
export interface Filters { q: string; status: string; priority: string; assigneeId: string; sort: string }
