import { Feedback, ValidatedForm } from '../components/Interface'
import { Avatar } from '../components/Icons'
import { useState, type FormEvent } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { organizationError, organizations } from '../api/organizations'
import type { Organization, Role } from '../types/organization'

export function OrganizationSettings({ org, userId }: { org: Organization; userId: string }) {
  const owner = org.role === 'OWNER'
  const manager = org.role !== 'MEMBER'
  const members = useQuery({ queryKey: ['members', org.id], queryFn: () => organizations.members(org.id) })
  const invites = useQuery({ queryKey: ['invites', org.id], queryFn: () => organizations.pending(org.id), enabled: manager })
  const client = useQueryClient()
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [link, setLink] = useState('')
  const [confirmName, setConfirmName] = useState('')
  const [activeSection, setActiveSection] = useState<'members' | 'invitations' | 'settings'>('members')

  async function act(action: () => Promise<unknown>, success: string) {
    setBusy(true); setError(''); setMessage('')
    try { await action(); setMessage(success) } catch (err) { setError(organizationError(err)) }
    finally { await client.invalidateQueries(); setBusy(false) }
  }
  function exitOrganization() {
    client.setQueryData<Organization[]>(['organizations'], list => list?.filter(item => item.id !== org.id))
    navigate('/', { replace: true })
  }
  function invite(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = e.currentTarget
    const data = new FormData(form)
    setLink('')
    void act(async () => {
      const result = await organizations.invite(org.id, String(data.get('email')), data.get('role') as Role)
      setLink(new URL(result.link, window.location.origin).href)
      form.reset()
    }, 'Invitation created.')
  }
  return (
    <div className="org-settings">
      <div className="page-header mb-0">
        <div>
          <p className="page-eyebrow">Organization / {org.name}</p>
          <h1>{org.name} settings</h1>
          <p className="page-subtitle">Manage your organization, members and invitations.</p>
        </div>
      </div>

      <div className="underline-tabs my-0">
        <div className="underline-tab-list">
          <a href="#org-members" className={'tab-link' + (activeSection === 'members' ? ' active' : '')}
            onClick={() => setActiveSection('members')}>
            Members{members.data ? <span className="tab-count">{members.data.length}</span> : null}
          </a>
          {manager && (
            <a href="#org-invitations" className={'tab-link' + (activeSection === 'invitations' ? ' active' : '')}
              onClick={() => setActiveSection('invitations')}>
              Invitations{invites.data ? <span className="tab-count">{invites.data.length}</span> : null}
            </a>
          )}
          {owner && (
            <a href="#org-settings" className={'tab-link' + (activeSection === 'settings' ? ' active' : '')}
              onClick={() => setActiveSection('settings')}>
              Settings
            </a>
          )}
        </div>
      </div>

      <Feedback error={error} message={message} />
      <fieldset disabled={busy} className="grid gap-5">
        <section id="org-members" className="org-card">
          <h2>Members</h2>
          <p className="org-card-desc">People with access to {org.name} projects and boards.</p>
          {members.isPending ? (
            <p className="loading" role="status">Loading members…</p>
          ) : members.isError ? (
            <p role="alert">{organizationError(members.error)}</p>
          ) : (
            <div className="overflow-x-auto border border-[#E5E5E5] rounded-md">
              <table>
                <thead>
                  <tr><th>Name</th><th>Email</th><th>Role</th><th>Actions</th></tr>
                </thead>
                <tbody>
                  {members.data.map(m => {
                    const self = m.userId === userId
                    const removable = m.role !== 'OWNER' && (self || owner || (org.role === 'ADMIN' && m.role === 'MEMBER'))
                    return (
                      <tr key={m.id}>
                        <td>
                          <span className="org-member-cell">
                            <Avatar name={m.name} size="sm" />
                            <span>{m.name}</span>
                          </span>
                        </td>
                        <td className="text-[#737373]">{m.email}</td>
                        <td>
                          {owner && m.role !== 'OWNER' ? (
                            <select aria-label={'Role for ' + m.name} value={m.role} onChange={e => {
                              const role = e.target.value as Role
                              if (role === 'OWNER' && !window.confirm('Transfer ownership to ' + m.name + '? Your role will become ADMIN.')) return
                              void act(() => organizations.role(org.id, m.id, role), 'Role updated.')
                            }}>
                              <option>MEMBER</option>
                              <option>ADMIN</option>
                              <option value="OWNER">Transfer ownership</option>
                            </select>
                          ) : (
                            <span className="role-pill">{m.role}</span>
                          )}
                        </td>
                        <td>
                          {removable && (
                            <button className="secondary" onClick={() => {
                              if (window.confirm(self ? 'Leave this organization?' : 'Remove ' + m.name + '?'))
                                void act(async () => { await organizations.remove(org.id, m.id); if (self) exitOrganization() }, 'Membership removed.')
                            }}>
                              {self ? 'Leave' : 'Remove'}
                            </button>
                          )}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>

        {manager && (
          <section id="org-invitations" className="org-card">
            <h2>Invitations</h2>
            <p className="org-card-desc">Generate a one-time invitation link valid for seven days.</p>
            <ValidatedForm className="org-invite-form" onSubmit={invite}>
              <label>Email address<input required type="email" maxLength={255} name="email" placeholder="colleague@company.com" /></label>
              <label>Invitation role
                <select name="role">
                  <option>MEMBER</option>
                  {owner && <option>ADMIN</option>}
                </select>
              </label>
              <button>Create invitation</button>
            </ValidatedForm>
            {link && (
              <div className="org-invite-link-box">
                <label>One-time invitation link<input readOnly value={link} /></label>
                <button type="button" className="secondary" onClick={() => navigator.clipboard.writeText(link).then(() => setMessage('Link copied.')).catch(() => setError('Select and copy the link.'))}>
                  Copy link
                </button>
              </div>
            )}
            <h3 className="mt-5 mb-2">Pending invitations</h3>
            {invites.isError ? (
              <p role="alert">{organizationError(invites.error)}</p>
            ) : invites.isPending ? (
              <p className="loading" role="status">Loading invitations…</p>
            ) : invites.data.length === 0 ? (
              <p className="text-sm text-[#737373] m-0">No pending invitations.</p>
            ) : (
              <ul className="org-pending-list">
                {invites.data.map(i => (
                  <li key={i.id}>
                    <span>
                      <strong className="font-medium text-[#171717]">{i.email}</strong>
                      <span className="text-[#737373]"> · {i.role} · expires {new Date(i.expiresAt).toLocaleDateString()}</span>
                    </span>
                    <button className="secondary" onClick={() => void act(async () => { await organizations.revoke(org.id, i.id); setLink('') }, 'Invitation revoked.')}>
                      Revoke
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </section>
        )}

        {owner && (
          <section id="org-settings" className="org-card">
            <h2>Organization</h2>
            <p className="org-card-desc">Update the organization display name or permanently delete this workspace.</p>
            <div className="org-settings-forms">
              <ValidatedForm className="grid gap-3" onSubmit={e => {
                e.preventDefault()
                const name = String(new FormData(e.currentTarget).get('name'))
                void act(() => organizations.rename(org.id, name), 'Organization renamed.')
              }}>
                <label>Organization name<input name="name" required maxLength={100} defaultValue={org.name} /></label>
                <div><button>Rename</button></div>
              </ValidatedForm>

              <ValidatedForm className="org-danger-zone grid gap-3" onSubmit={e => {
                e.preventDefault()
                if (confirmName === org.name)
                  void act(async () => { await organizations.delete(org.id); exitOrganization() }, 'Organization deleted.')
              }}>
                <label>Type {org.name} to confirm deletion<input value={confirmName} onChange={e => setConfirmName(e.target.value)} /></label>
                <div><button className="danger-btn" disabled={confirmName !== org.name}>Delete organization</button></div>
              </ValidatedForm>
            </div>
          </section>
        )}
      </fieldset>
    </div>
  )
}
