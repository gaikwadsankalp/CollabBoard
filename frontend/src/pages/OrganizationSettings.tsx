import { Feedback, ValidatedForm } from '../components/Interface'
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
  return <div className="org-settings">
    <h1>{org.name} settings</h1>
    <Feedback error={error} message={message} />
    <fieldset disabled={busy}>
      <section><h2>Members</h2>
        {members.isPending ? <p className="loading" role="status">Loading members…</p> : members.isError ? <p role="alert">{organizationError(members.error)}</p> :
          <div className="overflow-x-auto"><table><thead><tr><th>Name</th><th>Email</th><th>Role</th><th>Actions</th></tr></thead>
          <tbody>{members.data.map(m => {
            const self = m.userId === userId
            const removable = m.role !== 'OWNER' && (self || owner || (org.role === 'ADMIN' && m.role === 'MEMBER'))
            return <tr key={m.id}><td>{m.name}</td><td>{m.email}</td><td>{owner && m.role !== 'OWNER' ?
              <select aria-label={'Role for ' + m.name} value={m.role} onChange={e => {
                const role = e.target.value as Role
                if (role === 'OWNER' && !window.confirm('Transfer ownership to ' + m.name + '? Your role will become ADMIN.')) return
                void act(() => organizations.role(org.id, m.id, role), 'Role updated.')
              }}><option>MEMBER</option><option>ADMIN</option><option value="OWNER">Transfer ownership</option></select> : m.role}</td>
              <td>{removable && <button className="secondary" onClick={() => {
                if (window.confirm(self ? 'Leave this organization?' : 'Remove ' + m.name + '?'))
                  void act(async () => { await organizations.remove(org.id, m.id); if (self) exitOrganization() }, 'Membership removed.')
              }}>{self ? 'Leave' : 'Remove'}</button>}</td></tr>
          })}</tbody></table></div>}
      </section>
      {manager && <section><h2>Invitations</h2>
        <ValidatedForm onSubmit={invite}><label>Email address<input required type="email" maxLength={255} name="email" /></label>
          <label>Invitation role<select name="role"><option>MEMBER</option>{owner && <option>ADMIN</option>}</select></label>
          <button>Create invitation</button></ValidatedForm>
        {link && <div><label>One-time invitation link<input readOnly value={link} /></label>
          <button className="secondary" onClick={() => navigator.clipboard.writeText(link).then(() => setMessage('Link copied.')).catch(() => setError('Select and copy the link.'))}>Copy link</button></div>}
        <h3>Pending invitations</h3>{invites.isError ? <p role="alert">{organizationError(invites.error)}</p> :
          invites.isPending ? <p className="loading" role="status">Loading invitations…</p> : invites.data.length === 0 ? <p>No pending invitations.</p> :
          <ul>{invites.data.map(i => <li key={i.id}>{i.email} · {i.role} · expires {new Date(i.expiresAt).toLocaleDateString()}
            <button className="secondary" onClick={() => void act(async () => { await organizations.revoke(org.id, i.id); setLink('') }, 'Invitation revoked.')}>Revoke</button></li>)}</ul>}
      </section>}
      {owner && <section><h2>Organization</h2>
        <ValidatedForm onSubmit={e => { e.preventDefault(); const name = String(new FormData(e.currentTarget).get('name'))
          void act(() => organizations.rename(org.id, name), 'Organization renamed.') }}>
          <label>Organization name<input name="name" required maxLength={100} defaultValue={org.name} /></label><button>Rename</button></ValidatedForm>
        <ValidatedForm onSubmit={e => { e.preventDefault(); if (confirmName === org.name)
          void act(async () => { await organizations.delete(org.id); exitOrganization() }, 'Organization deleted.') }}>
          <label>Type {org.name} to confirm deletion<input value={confirmName} onChange={e => setConfirmName(e.target.value)} /></label>
          <button disabled={confirmName !== org.name}>Delete organization</button></ValidatedForm>
      </section>}
    </fieldset>
  </div>
}
