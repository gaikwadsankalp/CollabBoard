export type Role = 'OWNER' | 'ADMIN' | 'MEMBER'
export interface Organization { id: string; name: string; role: Role }
export interface Member { id: string; userId: string; name: string; email: string; role: Role }
export interface Invitation { id: string; email: string; role: Role; expiresAt: string }
export interface CreatedInvitation { invitation: Invitation; link: string }
