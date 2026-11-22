// @vitest-environment jsdom
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { OrganizationSettings } from '../../src/pages/OrganizationSettings'
import { AcceptInvitation } from '../../src/pages/AcceptInvitation'
import { Workspace } from '../../src/pages/Workspace'
import { organizations } from '../../src/api/organizations'
import type { Role } from '../../src/types/organization'

vi.mock('../../src/api/organizations', async importOriginal => {
  const original = await importOriginal<typeof import('../../src/api/organizations')>()
  return { ...original, organizations: { members: vi.fn(), pending: vi.fn(), accept: vi.fn(), role: vi.fn(),
    mine: vi.fn(), create: vi.fn(), get: vi.fn() } }
})
const account = { id: 'alice', name: 'Alice', email: 'alice@example.test' }
const team = { id: 'alpha', name: 'Alpha', role: 'OWNER' as Role }
const roster = [
  { id: 'one', userId: 'alice', name: 'Alice', email: account.email, role: 'OWNER' as Role },
  { id: 'two', userId: 'bob', name: 'Bob', email: 'bob@example.test', role: 'MEMBER' as Role },
]
beforeEach(() => {
  vi.mocked(organizations.members).mockResolvedValue(roster)
  vi.mocked(organizations.pending).mockResolvedValue([])
})
afterEach(() => { cleanup(); vi.clearAllMocks(); vi.restoreAllMocks() })
function settings(role: Role) {
  render(<MemoryRouter><QueryClientProvider client={new QueryClient()}>
    <OrganizationSettings org={{ ...team, role }} userId={role === 'MEMBER' ? 'bob' : 'alice'} />
  </QueryClientProvider></MemoryRouter>)
}

test('member sees the roster and their leave action', async () => {
  settings('MEMBER')
  await screen.findByText('Bob')
  expect(screen.getByRole('button', { name: 'Leave' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Remove' })).toBeNull()
  expect(screen.queryByText('Create invitation')).toBeNull()
  expect(screen.queryByText('Delete organization')).toBeNull()
  expect(organizations.pending).not.toHaveBeenCalled()
})

test('admin can issue MEMBER invitations and cannot transfer ownership', async () => {
  settings('ADMIN')
  await screen.findByText('Bob')
  const select = screen.getByLabelText('Invitation role') as HTMLSelectElement
  expect([...select.options].map(o => o.value)).toEqual(['MEMBER'])
  expect(screen.queryByLabelText('Role for Bob')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Rename' })).toBeNull()
})

test('owner must confirm transfer and type the organization name before deletion', async () => {
  settings('OWNER')
  const select = await screen.findByLabelText('Role for Bob')
  const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
  fireEvent.change(select, { target: { value: 'OWNER' } })
  expect(organizations.role).not.toHaveBeenCalled()
  confirm.mockReturnValue(true)
  fireEvent.change(select, { target: { value: 'OWNER' } })
  await waitFor(() => expect(organizations.role).toHaveBeenCalledWith('alpha', 'two', 'OWNER'))
  const button = screen.getByRole('button', { name: 'Delete organization' }) as HTMLButtonElement
  expect(button.disabled).toBe(true)
  fireEvent.change(screen.getByLabelText('Type Alpha to confirm deletion'), { target: { value: 'Alpha' } })
  expect(button.disabled).toBe(false)
})

test('organization switch uses the selected organization route', async () => {
  const beta = { ...team, id: 'beta', name: 'Beta' }
  vi.mocked(organizations.mine).mockResolvedValue([team, beta])
  vi.mocked(organizations.get).mockImplementation(async id => id === 'alpha' ? team : beta)
  render(<MemoryRouter initialEntries={['/orgs/alpha']}><Routes><Route path="/orgs/:orgId" element={
    <Workspace userId="alice" settings={false}>{null}</Workspace>} /></Routes></MemoryRouter>)
  await screen.findByRole('heading', { name: 'Alpha' })
  fireEvent.change(screen.getByLabelText('Organization'), { target: { value: 'beta' } })
  await screen.findByRole('heading', { name: 'Beta' })
})

test('accept uses the link token only after the signed-in user chooses to join', async () => {
  const token = 'x'.repeat(43)
  vi.mocked(organizations.accept).mockResolvedValue(team)
  render(<MemoryRouter initialEntries={['/invite/accept?token=' + token]}><Routes>
    <Route path="/invite/accept" element={<AcceptInvitation user={account} />} />
    <Route path="/orgs/alpha" element={<h1>Joined Alpha</h1>} /></Routes></MemoryRouter>)
  expect(organizations.accept).not.toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: 'Join organization' }))
  await screen.findByRole('heading', { name: 'Joined Alpha' })
  expect(organizations.accept).toHaveBeenCalledWith(token)
})
