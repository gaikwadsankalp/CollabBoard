import axios from 'axios'
import { api } from './auth'
import type { CreatedInvitation, Invitation, Member, Organization, Role } from '../types/organization'

const path = (id: string) => '/organizations/' + encodeURIComponent(id)
export const organizations = {
  mine: async () => (await api.get<Organization[]>('/organizations')).data,
  create: async (name: string) => (await api.post<Organization>('/organizations', { name })).data,
  get: async (id: string) => (await api.get<Organization>(path(id))).data,
  rename: (id: string, name: string) => api.patch(path(id), { name }),
  delete: (id: string) => api.delete(path(id)),
  members: async (id: string) => (await api.get<Member[]>(path(id) + '/members')).data,
  role: (id: string, member: string, role: Role) => api.patch(path(id) + '/members/' + member, { role }),
  remove: (id: string, member: string) => api.delete(path(id) + '/members/' + member),
  pending: async (id: string) => (await api.get<Invitation[]>(path(id) + '/invitations')).data,
  invite: async (id: string, email: string, role: Role) =>
    (await api.post<CreatedInvitation>(path(id) + '/invitations', { email, role })).data,
  revoke: (id: string, invite: string) => api.delete(path(id) + '/invitations/' + invite),
  accept: async (token: string) => (await api.post<Organization>('/invitations/accept', { token })).data,
}

export function organizationError(error: unknown): string {
  if (!axios.isAxiosError(error)) return 'Unable to complete the request.'
  const messages: Record<string, string> = {
    NOT_FOUND: 'Organization or resource not found.', FORBIDDEN: 'You do not have permission for this action.',
    OWNER_REQUIRED: 'Transfer ownership to another member first.', ALREADY_MEMBER: 'This person is already a member.',
    INVITATION_PENDING: 'A pending invitation already exists for this email.',
    INVITATION_EXPIRED: 'This invitation has expired.', INVITATION_USED: 'This invitation has already been accepted.',
    INVITATION_REVOKED: 'This invitation has been revoked.', INVITATION_EMAIL_MISMATCH: 'Sign in with the invited email.',
    RATE_LIMITED: 'Too many attempts. Please try again in a minute.', VALIDATION: 'Check the form and try again.',
  }
  return messages[error.response?.data?.code] ?? 'Unable to complete the request. Please try again.'
}
