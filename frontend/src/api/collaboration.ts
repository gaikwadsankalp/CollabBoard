import { api } from './auth'
import type { Page } from '../types/project'

export interface Comment {
  id: string; taskId: string; authorId: string; authorName: string; content: string; createdAt: string
}
export interface Activity {
  id: string; projectId: string; taskId: string; taskTitle: string; actorId: string; actorName: string
  action: string; oldValue: string | null; newValue: string | null; createdAt: string
}

export const collaboration = {
  comments: async (id: string) => (await api.get<Comment[]>('/tasks/' + id + '/comments')).data,
  add: async (id: string, content: string) => (await api.post<Comment>('/tasks/' + id + '/comments', { content })).data,
  remove: (id: string) => api.delete('/comments/' + id),
  history: async (id: string) => (await api.get<Activity[]>('/tasks/' + id + '/history')).data,
  activity: async (id: string, page: number) =>
    (await api.get<Page<Activity>>('/projects/' + id + '/activity', { params: { page, size: 10 } })).data,
}
